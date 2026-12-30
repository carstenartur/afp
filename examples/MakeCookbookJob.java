// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.StructuredField;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HexFormat;
import javax.imageio.ImageIO;

/** Generate tiny local reader fixtures without fonts, customer data or external profiles. */
public class MakeCookbookJob {
    private static final Charset EBCDIC = Charset.forName("IBM500");

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("new-directory");
        Path dir = Files.createDirectory(Path.of(args[0]));
        byte[] image = tile(96);
        Files.write(dir.resolve("image.afp"), image, StandardOpenOption.CREATE_NEW);
        job(dir.resolve("job.afp"), "A", image, image);
        job(dir.resolve("revision.afp"), "B", image, image);
        job(dir.resolve("darker.afp"), "A", image, tile(224));
    }

    private static void job(Path file, String revision, byte[] image, byte[] last) throws IOException {
        try (var out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)) {
            field(out, 0xd3a8a8, "PRINTJOB\0\0".getBytes(EBCDIC)); // BDT
            int page = 0;
            for (int group = 1; group <= 2; group++) {
                byte[] name = ("GROUP00" + group).getBytes(EBCDIC);
                field(out, 0xd3a8ad, name); // BNG
                if (group == 1) {
                    // Synthetic archive record matching the profile in docs/nop-profiles.md.
                    String note = "ARCHIV01" + "000000000001" + "JOB" + revision + "20260101";
                    field(out, 0xd3eeee, note.getBytes(Charset.forName("IBM273")));
                }
                // TLE with a fully qualified attribute name and a one-character value.
                var tag = new ByteArrayOutputStream();
                tag.write(hex("09020b00"));
                tag.write("Route".getBytes(EBCDIC));
                tag.write(hex("05360000"));
                tag.write(Integer.toString(group).getBytes(EBCDIC));
                field(out, 0xd3a090, tag.toByteArray());
                int pages = group == 1 ? 2 : 1;
                for (int i = 0; i < pages; i++) {
                    page++;
                    byte[] label = ("PAGE000" + page).getBytes(EBCDIC);
                    field(out, 0xd3a8af, label); // BPG
                    field(out, 0xd3a8c9, new byte[0]);
                    field(out, 0xd3a6af, hex("00000bb80bb800012c00012c000000")); // 1 inch square
                    field(out, 0xd3a9c9, new byte[0]);
                    out.write(page == 3 ? last : image);
                    field(out, 0xd3a9af, label); // EPG
                }
                field(out, 0xd3a9ad, name); // ENG
            }
            field(out, 0xd3a9a8, "PRINTJOB".getBytes(EBCDIC)); // EDT
        }
    }

    // One 8 x 8 IOCA tile with four constant grayscale JPEG bands in C, M, Y, K order.
    private static byte[] tile(int black) throws IOException {
        var out = new ByteArrayOutputStream();
        byte[] name = "INKS0001".getBytes(EBCDIC);
        field(out, 0xd3a8fb, name); // BIM
        field(out, 0xd3a8c7, new byte[0]);
        field(out, 0xd3a66b, hex("034301084b00000bb80bb8094c02000008000008"));
        field(out, 0xd3ac6b, hex("011700000000000000002d000000000000000000002d0001"));
        field(out, 0xd3abfb, hex("0005030410"));
        field(out, 0xd3a6fb, hex("001770177000100010"));
        field(out, 0xd3a9c7, new byte[0]);
        var data = new ByteArrayOutputStream();
        var tile = new DataOutputStream(data);
        tile.write(hex("70009101fffebb000200008c00b5080000000000000000b609000000080000000802"));
        tile.write(hex("95028301960120980504080808089b09000400000008080808"));
        int band = 0;
        for (int level : new int[]{64, 128, 32, black}) {
            var plane = new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_GRAY);
            for (int y = 0; y < 8; y++)
                for (int x = 0; x < 8; x++) plane.getRaster().setSample(x, y, 0, level);
            var jpeg = new ByteArrayOutputStream();
            if (!ImageIO.write(plane, "jpeg", jpeg)) throw new IOException("Missing JPEG writer");
            tile.writeShort(0xfe9c);
            tile.writeShort(jpeg.size() + 3);
            tile.writeByte(++band);
            tile.writeShort(0);
            jpeg.writeTo(tile);
        }
        tile.write(hex("8d0093007100"));
        field(out, 0xd3eefb, data.toByteArray());
        field(out, 0xd3a9fb, name); // EIM
        return out.toByteArray();
    }

    private static byte[] hex(String s) {
        return HexFormat.of().parseHex(s);
    }

    private static void field(OutputStream out, int id, byte[] body) throws IOException {
        new StructuredField(id, 0, 0, body).write(out);
    }
}
