// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;

/** Immutable, caller-selected NOP interpretation. See docs/nop-profiles.md for the profile syntax. */
public final class NopProfile {
    private static final Charset EBCDIC = Charset.forName("IBM500");
    private static final byte[] XT = "AIOX2AFP".getBytes(EBCDIC);
    private enum Format { FIXED, DELIMITED, PAIRS, TLV, INFOPRINT, JSON, XML }
    private enum Scope { ANY, DOCUMENT, PAGE_GROUP, PAGE, INDEX }
    private record Slice(String key, int offset, int width, boolean date) {}

    private final String name;
    private final Format format;
    private final Charset encoding;
    private final byte[] prefix;
    private final Scope scope;
    private final boolean multipart;
    private final List<Slice> slices = new ArrayList<>();
    private final String[] columns;
    private final String separator;
    private final String assignment;

    /** Read up to 64 KiB of UTF-8 Java properties. The stream remains open. */
    public static NopProfile load(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(65537);
        if (bytes.length > 65536) throw new IOException("NOP profile size limit");
        var p = new Properties();
        try {
            p.load(new StringReader(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()));
            return new NopProfile(p);
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid NOP profile option");
        }
    }

    /** RICOH InfoPrint XT level zero, using IBM500 for EBCDIC text. */
    public static NopProfile infoPrintXt() {
        var p = new Properties();
        p.setProperty("name","InfoPrint XT");
        p.setProperty("format","infoprint");
        try { return new NopProfile(p); }
        catch (IOException e) { throw new IllegalStateException(e); }
    }

    private static String option(Properties p, String key, String fallback) throws IOException {
        String s = (String)p.remove(key);
        if (s == null) s = fallback;
        if (s == null || s.isEmpty()) throw new IOException("Missing NOP profile option " + key);
        return s;
    }

    private NopProfile(Properties p) throws IOException {
        name = option(p,"name",null);
        if (name.isBlank() || name.length() > 128) throw new IOException("Invalid NOP profile name");
        format = Format.valueOf(option(p,"format",null).toUpperCase(Locale.ROOT));
        scope = Scope.valueOf(option(p,"scope","ANY").toUpperCase(Locale.ROOT));
        encoding = Charset.forName(option(p,"encoding",format == Format.INFOPRINT ? "IBM500" : "UTF-8"));
        if (format == Format.INFOPRINT) {
            prefix = XT;
            multipart = false;
        } else {
            multipart = switch (option(p,"multipart","false")) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IOException("Invalid NOP multipart setting");
            };
            if (p.containsKey("signatureHex")) {
                prefix = HexFormat.of().parseHex(option(p,"signatureHex",null));
            } else if (p.containsKey("signature")) {
                ByteBuffer b = encoding.newEncoder().encode(CharBuffer.wrap(option(p,"signature",null)));
                prefix = new byte[b.remaining()];
                b.get(prefix);
            } else prefix = new byte[0];
        }
        if (format == Format.FIXED) {
            int total = 0;
            for (String item : option(p,"fields",null).split(",",-1)) {
                String[] a = item.split(":",-1);
                if (a.length < 3 || a.length > 4 || a[0].isBlank()
                        || a.length == 4 && !a[3].equals("yyyyMMdd"))
                    throw new IOException("Invalid NOP field description");
                int offset = Integer.parseInt(a[1]), width = Integer.parseInt(a[2]);
                if (offset < 0 || offset > 1_048_576 || width < 1 || width > 1_048_576 - total || slices.size() >= 256)
                    throw new IOException("NOP field range limit");
                total += width;
                slices.add(new Slice(a[0],offset,width,a.length == 4));
            }
        }
        if (format == Format.DELIMITED) {
            columns = option(p,"columns",null).split(",",-1);
            if (columns.length > 256 || Arrays.stream(columns).anyMatch(String::isBlank))
                throw new IOException("Invalid NOP columns");
        } else columns = new String[0];
        separator = switch (format) {
            case PAIRS -> option(p,"separator",";");
            case DELIMITED -> option(p,"separator","|");
            default -> "";
        };
        assignment = format == Format.PAIRS ? option(p,"assignment","=") : "";
        if (separator.length()>32 || assignment.length()>32 || !separator.isEmpty() && separator.equals(assignment))
            throw new IOException("Invalid NOP delimiters");
        if (!p.isEmpty()) throw new IOException("Unknown or conflicting NOP profile option");
    }

    /** Create one independent session for each AFP stream. */
    public NopDecoder decoder() { return new Session(); }

    private boolean matches(AfpScanner.Scope s) {
        return switch (scope) {
            case ANY -> true;
            case PAGE -> s.page() != 0;
            case INDEX -> s.index() != 0;
            case PAGE_GROUP -> s.page() == 0 && !s.groups().isEmpty();
            case DOCUMENT -> s.document() != 0 && s.groups().isEmpty() && s.page() == 0 && s.index() == 0;
        };
    }

    private final class Session implements NopDecoder {
        private ByteArrayOutputStream parts;
        private AfpScanner.Scope owner;
        private int count, next;
        private long ordinal, offset;

        @Override public List<Value> decode(AfpScanner.Entry entry) throws IOException {
            try {
                var field = entry.field();
                if (field.identifier() != 0xd3eeee || !matches(entry.scope())) {
                    finish();
                    return List.of();
                }
                byte[] b = field.payload();
                if (b.length < prefix.length || !Arrays.equals(b,0,prefix.length,prefix,0,prefix.length)) {
                    finish();
                    return List.of();
                }
                if (multipart) {
                    int i = prefix.length;
                    if (b.length < i + 2) throw new IOException("Short NOP fragment");
                    int part = b[i++] & 255, total = b[i++] & 255;
                    if (parts == null) {
                        parts = new ByteArrayOutputStream();
                        parts.writeBytes(prefix);
                        owner = entry.scope();
                        next = 1;
                        count = total;
                    } else if (entry.ordinal() != ordinal + 1 || offset != entry.offset() || !owner.equals(entry.scope())) {
                        throw new IOException("Discontinuous NOP fragments");
                    }
                    if (part != next || count != total || part > total || total > 64
                            || b.length - i > 1_048_576 - parts.size()) throw new IOException("Invalid NOP sequence or size");
                    parts.write(b,i,b.length-i);
                    ordinal = entry.ordinal();
                    offset = entry.offset()+field.encodedLength();
                    next++;
                    if (part < count) return List.of();
                    b = parts.toByteArray();
                    parts = null;
                }
                return interpret(b);
            } catch (IOException e) {
                parts = null;
                throw e;
            }
        }

        @Override public void finish() throws IOException {
            if (parts != null) {
                parts = null;
                throw new IOException("Incomplete NOP fragments");
            }
        }
    }

    /** Collect atomically so a malformed final field cannot publish partial metadata. */
    static final class Output {
        private final List<NopDecoder.Value> values = new ArrayList<>();
        private final String profile;
        private int budget = 1_048_576;
        Output(String profile) { this.profile = profile; }
        void add(String key, String value) throws IOException {
            if (key.isBlank() || key.length() > 1024 || values.size() >= 1024
                    || (budget -= key.length()+value.length()) < 0) throw new IOException("NOP key or output limit");
            values.add(new NopDecoder.Value(profile,key,value));
        }
    }

    private String text(byte[] b, int start, int length) throws IOException {
        return encoding.newDecoder().decode(ByteBuffer.wrap(b,start,length)).toString();
    }

    private List<NopDecoder.Value> interpret(byte[] b) throws IOException {
        var out = new Output(name);
        int start = prefix.length;
        switch (format) {
            case FIXED -> {
                for (Slice f : slices) {
                    if (f.offset > b.length - f.width) throw new IOException("Short fixed NOP field");
                    String s = text(b,f.offset,f.width);
                    if (f.date) {
                        if (s.length()!=8) throw new IOException("Invalid NOP date");
                        try { s = LocalDate.parse(s,DateTimeFormatter.BASIC_ISO_DATE).toString(); }
                        catch (DateTimeParseException e) { throw new IOException("Invalid NOP date"); }
                    }
                    out.add(f.key,s);
                }
            }
            case DELIMITED, PAIRS -> {
                String s = text(b,start,b.length-start);
                String[] parts = s.split(Pattern.quote(separator),1025);
                if (format == Format.DELIMITED) {
                    if (parts.length != columns.length) throw new IOException("Unexpected NOP column count");
                    for (int i=0;i<columns.length;i++) out.add(columns[i],parts[i]);
                } else {
                    for (String part : parts) {
                        int i = part.indexOf(assignment);
                        if (i <= 0) throw new IOException("Malformed NOP pair");
                        out.add(part.substring(0,i),part.substring(i+assignment.length()));
                    }
                }
            }
            case TLV -> {
                for (int i=start;i<b.length;) {
                    if (b.length-i < 3) throw new IOException("Short NOP TLV");
                    int length = (b[i+1]&255)*256+(b[i+2]&255);
                    if (length > b.length-i-3) throw new IOException("Short NOP value");
                    out.add(HexFormat.of().toHexDigits(b[i]),HexFormat.of().formatHex(b,i+3,i+3+length));
                    i += length+3;
                }
            }
            case INFOPRINT -> infoPrint(b,out);
            case JSON -> NopStructuredData.json(text(b,start,b.length-start),out);
            case XML -> NopStructuredData.xml(text(b,start,b.length-start),out);
        }
        return List.copyOf(out.values);
    }

    // G550-1339-07, pp. 92–95. Offsets here are relative to the payload, not the 5A marker.
    private void infoPrint(byte[] b, Output out) throws IOException {
        if (b.length < 21 || b[8]!=0 || b[9]!=0) throw new IOException("Unsupported InfoPrint XT NOP level or size");
        String key = new String(b,10,8,EBCDIC);
        int flags = b[18]&255, n = (b[19]&255)*256+(b[20]&255);
        if (b.length != n+21) throw new IOException("Invalid InfoPrint XT length");
        switch (key) {
            case "CTLHEADR" -> {
                if (n != 0) throw new IOException("Invalid InfoPrint XT header");
                out.add("CTLHEADR.XRXOTEXT",Boolean.toString((flags&128)!=0));
                out.add("CTLHEADR.XRXCDJDE",Boolean.toString((flags&64)!=0));
            }
            case "XRXOTEXT" -> {
                out.add(key,text(b,21,n));
                out.add("XRXOTEXT.suspend",Boolean.toString((flags&128)!=0));
            }
            case "XRXCDJDE" -> out.add(key,text(b,21,n));
            case "AFPRLEVL" -> {
                if (n != 2) throw new IOException("Invalid InfoPrint XT resource level");
                out.add(key,HexFormat.of().formatHex(b,21,b.length));
            }
            case "XRXHCINK" -> out.add("XRXHCINK.hex",HexFormat.of().formatHex(b,21,b.length));
            default -> throw new IOException("Unsupported InfoPrint XT keyword");
        }
    }
}
