package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Arrays;

/** An isolated image uses the document decoder, limits and optional colour transform. */
final class StandaloneImage implements AfpListener {
    private final ImageObjectReader image;
    private byte[] name;
    private boolean recover;
    private int parts, expected;

    StandaloneImage(DocumentBudget budget, CmykTransform transform) {
        var decoder = new IocaImageReader(16_000_000, true);
        decoder.cmyk(transform);
        image = new ImageObjectReader(budget, decoder);
    }

    PageModel.Image read(InputStream input, boolean recover) throws IOException {
        this.recover = recover;
        new AfpParser().parseImage(input, this);
        if (recover && parts != 3) throw new IOException("Incomplete recovery layout");
        return image.finish();
    }

    @Override public void field(StructuredField field) {
        try {
            if (field.identifier()==0xd3eeee) return;
            if (field.flags() != 0) throw new IOException("Unsupported image flags");
            switch (field.identifier()) {
                case 0xd3a8fb -> {
                    name = field.body();
                    if (name.length != 0 && name.length != 8) throw new IOException("Invalid image name");
                }
                case 0xd3a9fb -> {
                    byte[] end = field.body();
                    boolean any = (end.length == 2 || end.length == 8) && end[0] == -1 && end[1] == -1;
                    if (end.length != 0 && !any && !Arrays.equals(name, end))
                        throw new IOException("Mismatched image name");
                }
                case 0xd3eefb -> image.field(recover ? repair(field) : field);
                default -> image.field(field);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Only the length bytes of a complete header are repaired. No scanning pixel data for delimiters.
    private StructuredField repair(StructuredField field) throws IOException {
        byte[] b = field.body();
        switch (++parts) {
            case 1 -> {
                // Begin segment/content, Image Size, uncompressed encoding, IDE size 1,
                // optional default LUT identifier, and an empty Image Data header.
                int at = b.length - 4;
                if ((at != 23 && at != 26)
                        || !Arrays.equals(b,0,7,new byte[]{0x70,0,(byte)0x91,1,-1,(byte)0x94,9},0,7)
                        || !Arrays.equals(b,16,23,new byte[]{(byte)0x95,2,3,1,(byte)0x96,1,1},0,7)
                        || at == 26 && !Arrays.equals(b,23,26,new byte[]{(byte)0x97,1,0},0,3)
                        || !Arrays.equals(b,at,b.length,new byte[]{(byte)0xfe,(byte)0x92,0,0},0,4))
                    throw new IOException("Expected a zero-length bilevel image header");
                var size = IocaImageSize.read(Arrays.copyOfRange(b,7,16));
                long bytes = ((size.width()+7L)/8) * size.height();
                if (bytes > 65527) throw new IOException("Recovery requires one raster field");
                expected = (int) bytes;
                b[at+2] = (byte)(expected >>> 8);
                b[at+3] = (byte)expected;
                return new StructuredField(field.identifier(),0,field.reserved(),b);
            }
            case 2 -> {
                if (b.length != expected) throw new IOException("Incorrect raster length");
            }
            case 3 -> {
                if (!Arrays.equals(b,new byte[]{(byte)0x93,0,0x71,0}))
                    throw new IOException("Incorrect image terminator");
            }
            default -> throw new IOException("Excess image data");
        }
        return field;
    }
}
