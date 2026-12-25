package io.github.carstenartur.afp.model;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Single-byte code page mapping to graphic character identifiers, not Unicode. */
public record FocaCodePage(Map<Integer, String> glyphs) {
    public FocaCodePage {
        glyphs = Map.copyOf(glyphs);
        for (var entry : glyphs.entrySet()) {
            if (entry.getKey() < 0 || entry.getKey() > 255)
                throw new IllegalArgumentException("Invalid single-byte code");
            String id = entry.getValue();
            if (id.isBlank() || id.length() > 8)
                throw new IllegalArgumentException("Invalid graphic character identifier");
        }
    }

    /** Unknown codes remain unresolved; no implicit replacement glyph. */
    public Optional<String> glyph(int unsignedCode) {
        if (unsignedCode < 0 || unsignedCode > 255)
            throw new IllegalArgumentException("Invalid single-byte code");
        return Optional.ofNullable(glyphs.get(unsignedCode));
    }

    /** Resolve all bytes atomically, retaining graphic character identity. */
    public java.util.List<String> decode(byte[] bytes) throws java.io.IOException {
        Objects.requireNonNull(bytes);
        var result = new java.util.ArrayList<String>(bytes.length);
        for (byte value : bytes) {
            int code = Byte.toUnsignedInt(value);
            String id = glyphs.get(code);
            if (id == null) throw new java.io.IOException("Unresolved FOCA code: " + code);
            result.add(id);
        }
        return java.util.List.copyOf(result);
    }
}
