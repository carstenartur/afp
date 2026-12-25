package io.github.carstenartur.afp;

import java.io.IOException;

/** Presentation text coordinate space, independent of physical page dimensions. */
record PresentationTextDescriptor(double inlineScale, double baselineScale,
                                  int inlineExtent, int baselineExtent) {
    static PresentationTextDescriptor read(byte[] body) throws IOException {
        if (body.length != 14 || body[0] != 0 || body[1] != 0
                || body[12] != 0 || body[13] != 0)
            throw new IOException("Unsupported presentation text descriptor");
        int xUnits = number(body, 2, 2), yUnits = number(body, 4, 2);
        int x = number(body, 6, 3), y = number(body, 9, 3);
        if (xUnits == 0 || yUnits == 0 || x == 0 || y == 0
                || x > 0x7fffff || y > 0x7fffff)
            throw new IOException("Invalid presentation text geometry");
        return new PresentationTextDescriptor(720.0 / xUnits, 720.0 / yUnits, x, y);
    }

    private static int number(byte[] bytes, int offset, int length) {
        int value = 0;
        for (int i = 0; i < length; i++)
            value = (value << 8) | Byte.toUnsignedInt(bytes[offset + i]);
        return value;
    }
}
