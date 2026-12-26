package io.github.carstenartur.afp;

import java.awt.Font;
import java.awt.FontFormatException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.*;
import io.github.carstenartur.afp.model.DocumentLimits;

/** Immutable index of explicitly supplied, trusted sfnt files. No system font registration. */
public final class FontLibrary {
    static final FontLibrary EMPTY=new FontLibrary(Map.of());
    private final Map<String,DataObjectFonts.Member> entries;

    private FontLibrary(Map<String,DataObjectFonts.Member> entries) { this.entries=Map.copyOf(entries); }

    /** Load each file once. The limit covers aggregate input bytes at library construction. */
    public static FontLibrary load(List<Path> files,DocumentLimits limits) throws IOException {
        var budget=limits.newBudget();
        var index=new HashMap<String,DataObjectFonts.Member>();
        for (var file:files) {
            long length=Files.size(file);
            if (length<12 || length>=Integer.MAX_VALUE) throw new IOException("Invalid font length");
            budget.reserveEncodedBytes((int)length);
            byte[] data;
            try (var in=Files.newInputStream(file)) { data=in.readNBytes((int)length+1); }
            if (data.length!=length) throw new IOException("Font file changed during load");
            for (var entry:decode(data).entries.entrySet())
                if (index.putIfAbsent(entry.getKey(),entry.getValue())!=null)
                    throw new IOException("Ambiguous external font: "+entry.getKey());
        }
        return new FontLibrary(index);
    }

    static String key(String name) { return Normalizer.normalize(name,Normalizer.Form.NFC); }

    static FontLibrary decode(byte[] data) throws IOException {
        var b=java.nio.ByteBuffer.wrap(data);
        if (data.length<12) throw new IOException("Truncated sfnt");
        int tag=b.getInt(0);
        if (tag==0x74746366) {
            int count=b.getInt(8);
            if (count<1 || count>256 || count>(data.length-12)/4) throw new IOException("Invalid collection");
        } else if (tag!=0x00010000 && tag!=0x4f54544f) throw new IOException("Unsupported font format");
        try {
            String oid=FontObjectId.of(data);
            var fonts=Font.createFonts(new ByteArrayInputStream(data));
            var index=new HashMap<String,DataObjectFonts.Member>();
            for (int i=0;i<fonts.length;i++) {
                var tables=VerticalMetrics.read(data,i);
                var member=new DataObjectFonts.Member(fonts[i],tables,List.of(),oid,tag==0x74746366);
                var names=new HashSet<>(tables.names());
                names.add(fonts[i].getFontName(Locale.ENGLISH));
                for (String name:names) {
                    var existing=index.putIfAbsent(key(name),member);
                    if (existing!=null && existing!=member) throw new IOException("Ambiguous collection name: "+name);
                }
            }
            return new FontLibrary(index);
        } catch (FontFormatException | IllegalArgumentException e) {
            throw new IOException("Invalid sfnt font",e);
        }
    }

    DataObjectFonts.Member single() { return entries.values().iterator().next(); }
    DataObjectFonts.Member find(String name) { return entries.get(key(name)); }
}
