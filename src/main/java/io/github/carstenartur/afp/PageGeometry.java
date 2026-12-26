package io.github.carstenartur.afp;

import java.io.IOException;

/** Geometry in points, decoded from the supported page descriptor subset. */
record PageGeometry(double width, double height, double inlineScale, double baselineScale) {
    static PageGeometry read(byte[] body) throws IOException {
        if ((body.length != 15 && body.length != 12) || body[0] != 0 || body[1] != 0)
            throw new IOException("Unsupported page descriptor");
        int xu = number(body, 2, 2), yu = number(body, 4, 2);
        int x = number(body, 6, 3), y = number(body, 9, 3);
        if (xu == 0 || yu == 0 || x == 0 || y == 0 || x > 0x7fffff || y > 0x7fffff)
            throw new IOException("Invalid page geometry");
        double inline = 720.0 / xu, baseline = 720.0 / yu;
        return new PageGeometry(inline * x, baseline * y, inline, baseline);
    }

    private static int number(byte[] bytes, int offset, int length) {
        int value = 0;
        for (int i = 0; i < length; i++)
            value = (value << 8) | Byte.toUnsignedInt(bytes[offset + i]);
        return value;
    }
}
