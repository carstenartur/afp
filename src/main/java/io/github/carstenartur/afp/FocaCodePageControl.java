package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;

/** FOCA Reference 06, CPC D3A787, pp. 134–135; fixed single-byte subset. */
public record FocaCodePageControl(String defaultGlyphId, int defaultFlags,
                                  int groupLength, int spaceSection,
                                  int spaceCode, int useFlags) {
    public static FocaCodePageControl parse(byte[] body) throws IOException {
        if (body.length != 13 || Byte.toUnsignedInt(body[9]) != 10)
            throw new IOException("Unsupported CPC format");
        String id = new String(body, 0, 8, Charset.forName("IBM500")).stripTrailing();
        if (id.isBlank() || id.codePoints().anyMatch(Character::isISOControl))
            throw new IOException("Invalid default glyph identifier");
        return new FocaCodePageControl(id, Byte.toUnsignedInt(body[8]), 10,
                Byte.toUnsignedInt(body[10]), Byte.toUnsignedInt(body[11]),
                Byte.toUnsignedInt(body[12]));
    }
}
