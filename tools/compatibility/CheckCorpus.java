// SPDX-License-Identifier: MIT
import io.github.carstenartur.afp.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Offline check of caller-supplied originals. Never print document text or store renderings. */
public class CheckCorpus {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected a directory of local files");
        var root = Path.of(args[0]);
        var rows = Files.readAllLines(Path.of("tools/compatibility/rafptor.tsv"));
        var seen = new HashSet<String>();
        int total = 0, pages = 0;
        for (String line : rows.subList(1,rows.size())) {
            String[] col = line.split("\\t");
            String name = col[0];
            check(col.length == 6 && name.matches("[a-zA-Z0-9_]+[.]afp") && seen.add(name), "Bad manifest");
            byte[] data;
            try (var in = Files.newInputStream(root.resolve(name))) {
                data = in.readNBytes(1_048_577);
            }
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
            check(data.length <= 1_048_576 && data.length == Integer.parseInt(col[1]) && hash.equals(col[2]),
                    name + " size or digest");
            var out = new ByteArrayOutputStream();
            var stream = new ByteArrayInputStream(data);
            int fields = 0, begins = 0;
            for (StructuredField f; (f = StructuredField.read(stream)) != null; ) {
                f.write(out);
                fields++;
                if (f.identifier() == 0xd3a8af) begins++;
            }
            check(Arrays.equals(data, out.toByteArray()), name + " byte round trip");
            check(fields == Integer.parseInt(col[3]) && begins == Integer.parseInt(col[4]), name + " audit counts");
            String status = inspect(name,data,begins);
            System.out.printf("%s fields=%d pages=%d %s%n",name,fields,begins,status);
            total += fields;
            pages += begins;
        }
        check(seen.size() == 20 && total == 404 && pages == 3, "Incomplete comparison");
        System.out.printf("Verified %d inputs, %d fields, %d source pages%n",seen.size(),total,pages);
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static String inspect(String name, byte[] data, int pages) throws IOException {
        var in = new ByteArrayInputStream(data);
        if (pages > 0 || name.equals("afplib_hello.afp")) {
            // Big5 is an explicit diagnostic hypothesis, not a document default.
            var big5 = font("Big5");
            var mappings = name.equals("parseafp_in.afp")
                    ? Map.of("X1GT12",big5,"X1M40T",big5) : Map.<String,FontResource>of();
            var reader = new AfpPageReader(font("IBM500"),Map.of(),mappings);
            var results = new ArrayList<PageModel>();
            reader.read(in,page -> {
                new SvgRenderer(Writer.nullWriter()).render(page);
                results.add(page);
            },AfpResourceLibrary.EMPTY,0.4);
            check(results.size()==pages,name+" page delivery");
            int characters=0, vectors=0;
            for (var page : results) for (var mark : page.marks()) {
                while (mark instanceof PageModel.Positioned pos) mark=pos.mark();
                if (mark instanceof PageModel.Text text)
                    characters+=text.value().codePointCount(0,text.value().length());
                if (mark instanceof PageModel.Line || mark instanceof PageModel.Path) vectors++;
            }
            if (!mappings.isEmpty()) check(characters==51,name+" mapped text");
            else if (pages!=0) check(vectors>0,name+" missing artwork");
            return "characters="+characters+" vectors="+vectors;
        }
        if (name.equals("afplib_bim.afp")) {
            var image = new AfpPageReader().readImage(in);
            check(image.pixelWidth()==711 && image.pixelHeight()==497,name);
            return "image=711x497";
        }
        if (name.equals("afplib_IPDSpan.afp")) {
            var reader = new AfpPageReader();
            expectFailure(() -> reader.readImage(new ByteArrayInputStream(data)), "Empty IOCA image data");
            var image = reader.recoverBilevelImage(in);
            check(image.pixelWidth()==1344 && image.pixelHeight()==30,name);
            var source = new ByteArrayInputStream(data);
            int checked = 0;
            for (StructuredField f; (f=StructuredField.read(source))!=null;) {
                if (f.identifier()!=0xd3eefb || f.body().length!=5040) continue;
                for (byte value : f.body()) for (int bit=7; bit>=0; bit--) {
                    int argb = ((value>>bit)&1)==1 ? 0xff000000 : 0xffffffff;
                    check(image.pixel(checked++)==argb,name);
                }
            }
            check(checked==40320,name);
            return "explicit recovery, pixels="+checked;
        }
        String rejection = switch (name) {
            case "afplib_unknownSF.afp", "fop_expected_resource.afp" -> "Invalid AFP structure";
            case "fop_resource_name_mismatch.afp" -> "Page segment name mismatch";
            case "fop_expected_named_resource.afp" -> "Image exceeds position area";
            default -> null;
        };
        Operation apply = () -> {
            var library = AfpResourceLibrary.read(in);
            new AfpPageReader().read(InputStream.nullInputStream(),
                    page -> { throw new AssertionError("Unexpected page"); },library);
        };
        if (rejection==null) apply.run();
        else expectFailure(apply,rejection);
        String result = rejection==null ? "indexed" : "expected rejection ("+rejection+")";
        if (name.startsWith("fop_") && name.contains("resource")) {
            // Inspect the native raster independently of its outer resource and placement.
            var image = new IocaImageReader(1_000_000,true);
            var stream = new IocaParameterReader.Stream(image);
            var source = new ByteArrayInputStream(data);
            var packed = new ByteArrayOutputStream();
            for (StructuredField f; (f=StructuredField.read(source))!=null;)
                if (f.identifier()==0xd3eefb) {
                    stream.accept(f.body());
                    packed.write(f.body());
                }
            stream.finish();
            var raster = image.finish(0,0);
            boolean grayscale = name.startsWith("fop_expected");
            check(raster.pixelWidth()==(grayscale?221:608) && raster.pixelHeight()==(grayscale?96:200),name);
            int compared = compareSamples(name,packed.toByteArray(),raster,grayscale);
            result += " native="+raster.pixelWidth()+"x"+raster.pixelHeight()+" pixels="+compared;
        }
        return result;
    }

    // Independent unpacker for the two digest-pinned FOP layouts only. IPD
    // field boundaries can occur inside FE92 payloads or between parameters.
    private static int compareSamples(String name, byte[] packed, PageModel.Image image,
            boolean grayscale) throws IOException {
        var source = new DataInputStream(new ByteArrayInputStream(packed));
        int samples = 0;
        int expected = image.pixelWidth()*image.pixelHeight();
        while (source.available()>0) {
            int tag = source.readUnsignedByte();
            if (tag!=0xfe) {
                source.skipNBytes(source.readUnsignedByte());
                continue;
            }
            check(source.readUnsignedByte()==0x92,name+" expected raw image data");
            int bytes = source.readUnsignedShort();
            for (int i=0;i<bytes;i++) {
                int value = source.readUnsignedByte();
                // Each 608-pixel bilevel scan line ends at a byte boundary.
                int perByte = grayscale ? 1 : 8;
                for (int j=0;j<perByte;j++) {
                    int gray = grayscale ? value : 255 * (1 - ((value>>(7-j))&1));
                    int argb = 0xff000000 | gray*0x010101;
                    if (samples>=expected || image.pixel(samples)!=argb)
                        throw new AssertionError(name+" native pixel "+samples);
                    samples++;
                }
            }
        }
        check(samples==expected,name+" incomplete native image");
        return samples;
    }

    private static FontResource font(String charset) {
        return new FontResource("Monospaced",Charset.forName(charset),10,Map.of());
    }

    @FunctionalInterface interface Operation { void run() throws IOException; }

    private static void expectFailure(Operation operation,String reason) throws IOException {
        try {
            operation.run();
        } catch (IOException e) {
            if (e.getMessage()!=null && e.getMessage().startsWith(reason)) return;
            throw e;
        }
        throw new AssertionError("Expected "+reason);
    }
}
