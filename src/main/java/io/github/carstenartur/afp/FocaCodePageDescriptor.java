package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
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
        if (count < 1 || count > 65536)
            throw new IOException("Unsupported CPD entry count");
        return new FocaCodePageDescriptor(
                FocaNames.decode(body,0,32),
                (int) count, Short.toUnsignedInt(buffer.getShort(38)),
                Short.toUnsignedInt(buffer.getShort(40)),
                body.length == 44 ? OptionalInt.of(Short.toUnsignedInt(buffer.getShort(42)))
                        : OptionalInt.empty());
    }

    public void validateCount(FocaCodePageResource resource) throws IOException {
        int width=resource.control().groupLength()-9;
        int expected=switch (encodingScheme.orElse(0)) {
            case 0 -> width;
            case 0x0100,0x2100,0x6100 -> 1;
            case 0x0200,0x6200,0x8200 -> 2;
            default -> throw new IOException("Unknown FOCA encoding scheme");
        };
        if (width!=expected) throw new IOException("CPD and CPC disagree on code width");
        if (entryCount != resource.entries().size())
            throw new IOException("CPD entry count differs from CPI");
    }
}
