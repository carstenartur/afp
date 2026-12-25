package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/** FOCA Reference 06, CPI D38C87, pp. 140–141. Fixed ten-byte groups only. */
public final class FocaCodePageIndex {
    private FocaCodePageIndex() {}
    public record Entry(String glyphId, int usageFlags) {}

    /** Accumulates multiple CPI fields atomically within one single-byte resource. */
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
        if (groupLength != 10) throw new IOException("Unsupported CPI group format");
        if (body.length == 0 || body.length > 2560 || body.length % 10 != 0)
            throw new IOException("Invalid CPI length");
        var entries = new LinkedHashMap<Integer, Entry>();
        var charset = Charset.forName("IBM500");
        for (int offset = 0; offset < body.length; offset += 10) {
            String id = new String(body, offset, 8, charset).stripTrailing();
            if (id.isBlank() || id.codePoints().anyMatch(Character::isISOControl))
                throw new IOException("Invalid CPI glyph identifier");
            int flags = Byte.toUnsignedInt(body[offset + 8]);
            int code = Byte.toUnsignedInt(body[offset + 9]);
            if (entries.putIfAbsent(code, new Entry(id, flags)) != null)
                throw new IOException("Duplicate CPI code: " + code);
        }
        return Map.copyOf(entries);
    }
}
