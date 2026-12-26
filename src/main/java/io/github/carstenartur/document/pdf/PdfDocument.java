package io.github.carstenartur.document.pdf;

// Adapted from JavaPostScript PdfRenderer and PdfArchive, MIT, Copyright (c) 2026 Carsten Hammer.
import io.github.carstenartur.document.Page;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Streaming PDF 1.7 output. Discard partial output on failure. The caller owns the stream. */
public final class PdfDocument implements Page.Sink {
    private static final int MAX_OBJECTS = 500000;
    private final byte[] archive;
    private final String fileId;
    private final PdfFont font;
    private final IdentityHashMap<Object, Integer> photos = new IdentityHashMap<>();
    private final IdentityHashMap<Object, Integer> symbols = new IdentityHashMap<>();
    private int symbolCost;
    private boolean failed;
    private int fontId;

    public PdfDocument(OutputStream output, byte[] fontData) throws IOException {
        this(output, fontData, null, null, 128L << 20);
    }

    /**
     * The host supplies a trusted embeddable TrueType font and (for PDF/A-2b) a verified sRGB
     * profile and new 16-byte ID.
     */
    public PdfDocument(OutputStream output, byte[] fontData, byte[] profile, byte[] id, long limit)
            throws IOException {
        if (limit < 1 || limit > 9999999999L)
            throw new IllegalArgumentException("Invalid PDF size limit");
        if (profile != null
                && (profile.length < 132
                        || profile.length > 16777216
                        || id == null
                        || id.length != 16
                        || !tag(profile, 36, "acsp")
                        || !tag(profile, 16, "RGB ")
                        || !tag(profile, 12, "mntr")
                        || (profile[8] != 2 && profile[8] != 4)
                        || length(profile) != profile.length))
            throw new IllegalArgumentException(
                    "Expected trusted sRGB display profile and 16-byte ID");
        archive = profile == null ? null : profile.clone();
        fileId = profile == null ? "" : hex(id);
        font = fontData == null ? null : new PdfFont(fontData);
        out = new Limited(output, limit);
        offsets.add(0L);
        reserve();
        reserve();
        out.ascii("%PDF-1.7\n%");
        out.write(new byte[] {(byte) 0xe2, (byte) 0xe3, (byte) 0xcf, (byte) 0xd3, 10});
    }

    private static int length(byte[] p) {
        return (p[0] & 255) << 24 | (p[1] & 255) << 16 | (p[2] & 255) << 8 | (p[3] & 255);
    }

    private static boolean tag(byte[] p, int i, String s) {
        return s.equals(new String(p, i, 4, StandardCharsets.US_ASCII));
    }

    static String hex(byte[] data) {
        String digits = "0123456789ABCDEF";
        var s = new StringBuilder();
        for (byte b : data) s.append(digits.charAt((b & 255) >> 4)).append(digits.charAt(b & 15));
        return s.toString();
    }

    private static final class Limited extends OutputStream {
        final OutputStream target;
        final long limit;
        long count;

        Limited(OutputStream target, long limit) {
            this.target = Objects.requireNonNull(target);
            this.limit = limit;
        }

        private void space(int n) {
            if (n < 0 || n > limit - count)
                throw new IllegalArgumentException("limitcheck: PDF output bytes");
        }

        @Override
        public void write(int b) throws IOException {
            space(1);
            target.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            Objects.checkFromIndexSize(off, len, b.length);
            space(len);
            target.write(b, off, len);
            count += len;
        }

        void ascii(String value) throws IOException {
            write(value.getBytes(StandardCharsets.US_ASCII));
        }

        @Override
        public void flush() throws IOException {
            target.flush();
        }
    }

    private final Limited out;
    private final ArrayList<Long> offsets = new ArrayList<>();
    private final ArrayList<Integer> pages = new ArrayList<>();
    private boolean finished;

    int reserve() {
        if (offsets.size() > MAX_OBJECTS)
            throw new IllegalArgumentException("limitcheck: PDF objects");
        offsets.add(-1L);
        return offsets.size() - 1;
    }

    private void start(int id) throws IOException {
        if (offsets.get(id) != -1) throw new IllegalStateException("duplicate PDF object");
        offsets.set(id, out.count);
        out.ascii(id + " 0 obj\n");
    }

    private void end() throws IOException {
        out.ascii("\nendobj\n");
    }

    void object(int id, String body) throws IOException {
        start(id);
        out.ascii(body);
        end();
    }

    int stream(String dict, byte[] data) throws IOException {
        int id = reserve();
        start(id);
        out.ascii("<< " + dict + " /Length " + data.length + " >>\nstream\n");
        out.write(data);
        out.ascii("\nendstream");
        end();
        return id;
    }

    static String num(double x) {
        if (!Double.isFinite(x) || Math.abs(x) > 100000000)
            throw new IllegalArgumentException("PDF coordinate out of range");
        long n = Math.round(Math.abs(x) * 1000000);
        String sign = x < 0 && n != 0 ? "-" : "";
        if (n % 1000000 == 0) return sign + (n / 1000000);
        String fraction = Long.toString(1000000 + n % 1000000);
        int end = 7;
        while (fraction.charAt(end - 1) == '0') end--;
        return sign + (n / 1000000) + "." + fraction.substring(1, end);
    }

    @Override
    public void accept(Page page) throws IOException {
        if (finished || failed) throw new IllegalStateException("Closed or failed PDF");
        failed = true;
        double w = page.width(), h = page.height();
        if (!(w >= 1 && h >= 1 && w <= 14400 && h <= 14400))
            throw new IOException("PDF page outside 1..14400 pt");
        var c = new PdfCanvas(this);
        c.transform(1, 0, 0, -1, 0, h);
        page.replay(c);
        int content = stream("", c.content());
        int pageId = reserve();
        object(
                pageId,
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 "
                        + num(w)
                        + " "
                        + num(h)
                        + "] /Resources << "
                        + c.resources()
                        + " >> /Contents "
                        + content
                        + " 0 R >>");
        pages.add(pageId);
        failed = false;
    }

    int symbol(Object key, int cost, Page.Shape shape, boolean evenOdd, int fill)
            throws IOException {
        Integer old = symbols.get(key);
        if (old != null) return old;
        if (cost < 1 || cost > 100000 - symbolCost || symbols.size() >= 2048) return 0;
        var form = new PdfCanvas(this);
        form.path(shape, evenOdd, fill, null, null);
        int id =
                stream(
                        "/Type /XObject /Subtype /Form /Resources << >> /BBox " + form.bounds(),
                        form.content());
        symbols.put(key, id);
        symbolCost += cost;
        return id;
    }

    int photo(Object key, int w, int h, java.util.function.Supplier<byte[]> source)
            throws IOException {
        Integer old = photos.get(key);
        if (old != null) return old;
        byte[] bytes = source.get();
        int channels = jpegChannels(bytes, w, h);
        int id =
                stream(
                        "/Type /XObject /Subtype /Image /Width "
                                + w
                                + " /Height "
                                + h
                                + " /BitsPerComponent 8 /ColorSpace "
                                + (channels == 1 ? "/DeviceGray" : "/DeviceRGB")
                                + " /Filter /DCTDecode",
                        bytes);
        if (photos.size() < 256) photos.put(key, id);
        return id;
    }

    private static int jpegChannels(byte[] b, int w, int h) throws IOException {
        if (b.length < 4 || b[0] != -1 || b[1] != (byte) 0xd8)
            throw new IOException("JPEG signature");
        for (int p = 2; p < b.length - 3; ) {
            if (b[p++] != -1) break;
            while (p < b.length && b[p] == -1) p++;
            if (p > b.length - 3) break;
            int marker = b[p++] & 255;
            int len = (b[p] & 255) * 256 + (b[p + 1] & 255);
            if (len < 2 || len > b.length - p || marker == 218) break;
            if (marker >= 192 && marker <= 194 && len >= 8 && b[p + 2] == 8) {
                int n = b[p + 7] & 255;
                if ((n == 1 || n == 3)
                        && len == 8 + 3 * n
                        && h == (b[p + 3] & 255) * 256 + (b[p + 4] & 255)
                        && w == (b[p + 5] & 255) * 256 + (b[p + 6] & 255)) return n;
                break;
            }
            p += len;
        }
        throw new IOException("Unsupported JPEG or mismatched dimensions");
    }

    int fontId() throws IOException {
        if (font == null) throw new IOException("Text requires an embeddable TrueType font");
        if (fontId == 0) fontId = reserve();
        return fontId;
    }

    String encode(String text) throws IOException {
        return font.encode(text);
    }

    static byte[] metadata() {
        return """
        <?xpacket begin="\uFEFF" id="W5M0MpCehiHzreSzNTczkc9d"?>
        <x:xmpmeta xmlns:x="adobe:ns:meta/">
          <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
            <rdf:Description rdf:about="" xmlns:pdfaid="http://www.aiim.org/pdfa/ns/id/"
              pdfaid:part="2" pdfaid:conformance="B"/>
          </rdf:RDF>
        </x:xmpmeta>
        <?xpacket end="w"?>
        """
                .getBytes(StandardCharsets.UTF_8);
    }

    public void finish() throws IOException {
        if (finished || failed) throw new IllegalStateException("PDF finished");
        if (pages.isEmpty()) throw new IllegalStateException("PDF without pages");
        finished = true;
        if (fontId != 0) font.write(this, fontId);
        var kids = new StringBuilder();
        for (int id : pages) kids.append(id).append(" 0 R ");
        object(2, "<< /Type /Pages /Count " + pages.size() + " /Kids [" + kids + "] >>");
        String catalog = "";
        if (archive != null) {
            int metadata = stream("/Type /Metadata /Subtype /XML", metadata());
            int profile = stream("/N 3", archive);
            int intent = reserve();
            object(
                    intent,
                    "<< /Type /OutputIntent /S /GTS_PDFA1 /OutputConditionIdentifier (sRGB)"
                        + " /DestOutputProfile "
                            + profile
                            + " 0 R >>");
            catalog = " /Metadata " + metadata + " 0 R /OutputIntents [" + intent + " 0 R]";
        }
        object(1, "<< /Type /Catalog /Pages 2 0 R" + catalog + " >>");
        long xref = out.count;
        out.ascii("xref\n0 " + offsets.size() + "\n0000000000 65535 f \n");
        for (int i = 1; i < offsets.size(); i++) {
            long offset = offsets.get(i);
            if (offset < 0) throw new IllegalStateException("missing PDF object");
            out.ascii(Long.toString(10000000000L + offset).substring(1) + " 00000 n " + "\n");
        }
        out.ascii(
                "trailer\n<< /Size "
                        + offsets.size()
                        + " /Root 1 0 R"
                        + (archive == null ? "" : " /ID [<" + fileId + "><" + fileId + ">]")
                        + " >>\nstartxref\n"
                        + xref
                        + "\n%%EOF\n");
        out.flush();
    }
}
