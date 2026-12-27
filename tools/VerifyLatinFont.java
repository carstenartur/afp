import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.StructuredField;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.file.*;
import java.util.*;

/** Local test only. Supply the external CZH200 font and IBM registry mappings as hex-code GCGID rows. */
public class VerifyLatinFont {
    private static final Charset NAMES=Charset.forName("IBM500");
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s); }

    private static void write(OutputStream out, int id, byte[]... parts) throws IOException {
        var body=new ByteArrayOutputStream();
        for (byte[] part:parts) body.writeBytes(part);
        new StructuredField(id,0,0,body.toByteArray()).write(out);
    }

    private record Mapping(int id, SortedMap<String,Integer> codes) {
        static Mapping load(int id, Path path) throws IOException {
            var codes=new TreeMap<String,Integer>();
            for (String line:Files.readAllLines(path)) {
                if (!line.matches("[0-9A-F]{2} [A-Z0-9]{8}")) throw new IOException("Invalid mapping row");
                int code=Integer.parseInt(line.substring(0,2),16);
                if (code<64 || code>254 || codes.containsValue(code)
                        || codes.put(line.substring(3),code)!=null) throw new IOException("Invalid code or duplicate");
            }
            if (codes.size()!=191) throw new IOException("Incomplete registry");
            return new Mapping(id,codes);
        }

        byte[] name() { return String.format(Locale.ROOT,"T1V%05d",id).getBytes(NAMES); }

        byte[] resource() throws IOException {
            var cp=new ByteArrayOutputStream();
            write(cp,0xd3a887,name());
            write(cp,0xd3a687,ByteBuffer.allocate(42).putShort(32,(short)8).putInt(34,codes.size())
                    .putShort(40,(short)id).array());
            write(cp,0xd3a787,"SP010000".getBytes(NAMES),hex("800a004088"));
            var index=new ByteArrayOutputStream();
            for (var entry:codes.entrySet()) {
                index.writeBytes(entry.getKey().getBytes(NAMES));
                index.write(0);
                index.write(entry.getValue());
            }
            write(cp,0xd38c87,index.toByteArray());
            write(cp,0xd3a987,name());
            return cp.toByteArray();
        }
    }

    private static String render(Path font,Mapping selected,Mapping encoded) throws IOException {
        var data=new ByteArrayOutputStream();
        write(data,0xd3a8a8);
        write(data,0xd3a8af);
        write(data,0xd3a8c9);
        write(data,0xd3a6af,hex("000009600960000a00000b00000000"));
        write(data,0xd3ab8a,hex("00320c028600"),"CZH200  ".getBytes(NAMES),hex("0c028500"),
                selected.name(),hex("04240502141f050500f00000050000000000000000000060"));
        write(data,0xd3a9c9);
        write(data,0xd3a89b);
        var text=new ByteArrayOutputStream();
        text.writeBytes("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789ÄÖÜäöüß"
                .getBytes(Charset.forName("IBM"+encoded.id())));
        encoded.codes().values().forEach(text::write);
        byte[] bytes=text.toByteArray();
        for (int i=0;i<bytes.length;i+=48) {
            var line=Arrays.copyOfRange(bytes,i,Math.min(i+48,bytes.length));
            write(data,0xd3ee9b,hex("2bd304c7006404d3"),ByteBuffer.allocate(2).putShort((short)(200+i*3)).array(),
                    hex("03f102"),new byte[]{(byte)(line.length+2),(byte)0xda},line);
        }
        write(data,0xd3a99b);
        write(data,0xd3a9af);
        write(data,0xd3a9a8);
        var svg=new StringWriter();
        try (var in=Files.newInputStream(font)) {
            var library=AfpResourceLibrary.read(in,new ByteArrayInputStream(selected.resource()));
            new AfpPageReader().read(new ByteArrayInputStream(data.toByteArray()),page -> {
                if (page.marks().size()!=bytes.length-2) throw new IOException("Unexpected glyph count");
                new SvgRenderer(svg).render(page);
            },library);
        }
        if (!svg.toString().contains("<path")) throw new IOException("Missing outlines");
        return svg.toString();
    }

    public static void main(String[] args) throws IOException {
        Path font=Path.of(args[0]);
        var german=Mapping.load(273,Path.of(args[1]));
        var international=Mapping.load(500,Path.of(args[2]));
        if (!german.codes().keySet().equals(international.codes().keySet())) throw new IOException("Different repertoires");
        var reference=render(font,german,german);
        if (!reference.equals(render(font,international,international))) throw new IOException("Output differs");
        if (reference.equals(render(font,international,german))) throw new IOException("Negative control failed");
        System.out.println("191 identifiers and German sample matched. Swapped mapping detected.");
    }
}
