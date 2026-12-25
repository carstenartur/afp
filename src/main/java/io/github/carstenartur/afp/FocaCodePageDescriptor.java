package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.OptionalInt;

/** FOCA Reference 06, CPD D3A687, printed page 138. */
public record FocaCodePageDescriptor(String description, int entryCount,
        int characterSetId, int codePageId, OptionalInt encodingScheme) {
    public static FocaCodePageDescriptor parse(byte[] body) throws IOException {
        if (body.length != 42 && body.length != 44)
            throw new IOException("Invalid CPD length");
        var buffer = ByteBuffer.wrap(body);
        if (Short.toUnsignedInt(buffer.getShort(32)) != 8)
            throw new IOException("Unsupported GCGID length");
        long count = Integer.toUnsignedLong(buffer.getInt(34));
        if (count < 1 || count > 256)
            throw new IOException("Unsupported single-byte CPD entry count");
        return new FocaCodePageDescriptor(
                new String(body, 0, 32, Charset.forName("IBM500")).stripTrailing(),
                (int) count, Short.toUnsignedInt(buffer.getShort(38)),
                Short.toUnsignedInt(buffer.getShort(40)),
                body.length == 44 ? OptionalInt.of(Short.toUnsignedInt(buffer.getShort(42)))
                        : OptionalInt.empty());
    }

    public void validateCount(FocaCodePageResource resource) throws IOException {
        if (entryCount != resource.entries().size())
            throw new IOException("CPD entry count differs from CPI");
    }
}
