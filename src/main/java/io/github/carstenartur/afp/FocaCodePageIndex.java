package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** FOCA Reference 06, CPI D38C87, pp. 140–141. Fixed and counted Unicode groups. */
public final class FocaCodePageIndex {
    private FocaCodePageIndex() {}
    public record Entry(String glyphId, int usageFlags, String unicode) {
        public Entry(String glyphId,int usageFlags) { this(glyphId,usageFlags,""); }
    }

    /** Accumulates multiple CPI fields atomically within one resource. */
    public static final class Builder {
        private final Map<Integer, Entry> entries = new LinkedHashMap<>();

        public void add(byte[] body, int groupLength) throws IOException {
            var next = parse(body, groupLength);
            for (int code : next.keySet()) {
                if (entries.containsKey(code))
                    throw new IOException("Duplicate CPI code across fields: " + code);
            }
            entries.putAll(next);
        }

        public Map<Integer, Entry> snapshot() {
            return Map.copyOf(entries);
        }
    }

    public static Map<Integer, Entry> parse(byte[] body, int groupLength) throws IOException {
        boolean mapped=groupLength==254 || groupLength==255;
        if (!mapped && groupLength!=10 && groupLength!=11) throw new IOException("Unsupported CPI group format");
        int fixed=groupLength==10 || groupLength==254 ? 10 : 11;
        if (body.length==0 || body.length>65535) throw new IOException("Invalid CPI length");
        var entries = new LinkedHashMap<Integer, Entry>();
        for (int offset=0;offset<body.length;) {
            if (body.length-offset<fixed+(mapped?1:0)) throw new IOException("Truncated CPI group");
            String id = FocaNames.decode(body,offset,8);
            if (id.isBlank() || id.codePoints().anyMatch(Character::isISOControl))
                throw new IOException("Invalid CPI glyph identifier");
            int flags = Byte.toUnsignedInt(body[offset + 8]);
            int code = Byte.toUnsignedInt(body[offset + 9]);
            if (fixed==11) code=(code<<8) | Byte.toUnsignedInt(body[offset+10]);
            offset+=fixed;
            String unicode="";
            if (mapped) {
                int count=body[offset++]&255;
                if (count>(body.length-offset)/4) throw new IOException("Truncated CPI Unicode mapping");
                var text=new StringBuilder(count);
                for (int i=0;i<count;i++,offset+=4) text.appendCodePoint(FocaCodePageControl.scalar(body,offset));
                unicode=text.toString();
            }
            if (entries.putIfAbsent(code, new Entry(id, flags,unicode)) != null)
                throw new IOException("Duplicate CPI code: " + code);
        }
        return Map.copyOf(entries);
    }
}
