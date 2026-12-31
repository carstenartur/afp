// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.imageio.AfpImageReader;
import io.github.carstenartur.afp.imageio.AfpImageWriter;
import io.github.carstenartur.document.desktop.DocumentReadParam;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.*;
import javax.imageio.stream.*;

/** Both providers on one classpath, with explicit synthetic, trusted PostScript input. */
public final class PostScriptCheck {
    private static final String PROGRAM = """
            %!PS-Adobe-3.0
            %%BoundingBox: 0 0 36 72
            %%Pages: 2
            %%EndComments
            1 1 1 setrgbcolor 0 0 36 72 rectfill 1 0 0 setrgbcolor 0 0 18 72 rectfill showpage
            1 1 1 setrgbcolor 0 0 36 72 rectfill 0 0 1 setrgbcolor 18 0 18 72 rectfill showpage
            """;

    public static void main(String[] args) throws IOException {
        var data = new ByteArrayOutputStream();
        var p = new DocumentReadParam();
        p.setDpi(300);
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(PROGRAM.getBytes(StandardCharsets.US_ASCII)));
             var out = new MemoryCacheImageOutputStream(data)) {
            var ps = ImageIO.getImageReaders(in).next();
            var afp = (AfpImageWriter) ImageIO.getImageWritersByFormatName("AFP").next();
            try {
                if (!ps.getFormatName().equals("PostScript")) throw new AssertionError("Wrong PS provider");
                ps.setInput(in);
                afp.setOutput(out);
                afp.prepareWriteSequence(null);
                var w = afp.getDefaultWriteParam();
                w.setDpi(p.getDpi());
                for (int i = 0; i < 2; i++)
                    afp.writeToSequence(new IIOImage(ps.read(i, p), null, null), w);
                afp.endWriteSequence();
                try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data.toByteArray()))) {
                    var reader = (AfpImageReader) ImageIO.getImageReaders(input).next();
                    try {
                        reader.setInput(input);
                        if (reader.getNumImages(true) != 2) throw new AssertionError("Missing page");
                        for (int i = 1; i >= 0; i--) {
                            var original = ps.read(i, p);
                            var result = reader.read(i, p);
                            if (result.getWidth() != 150 || result.getHeight() != 300
                                    || result.getRGB(i == 0 ? 10 : 130, 20) != (i == 0 ? 0xffff0000 : 0xff0000ff))
                                throw new AssertionError("Incorrect page, scale or colour");
                            for (int y = 0; y < 300; y++) for (int x = 0; x < 150; x++)
                                if (original.getRGB(x,y) != result.getRGB(x,y)) throw new AssertionError("Pixel changed");
                        }
                    } finally { reader.dispose(); }
                }
            } finally { ps.dispose(); afp.dispose(); }
        }
        System.out.println("Both ImageIO providers agree on 90,000 pixels at 300 dpi");
    }
}
