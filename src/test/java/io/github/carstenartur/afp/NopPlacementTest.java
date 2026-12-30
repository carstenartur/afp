package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.io.*;
import java.nio.charset.Charset;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class NopPlacementTest {
    private static final Charset EBCDIC = Charset.forName("IBM500");

    private static byte[] example(int gap) throws IOException {
        var out = new ByteArrayOutputStream();
        int i = 0;
        for (int id : new int[]{0xd3a8a8,0xd3a8af,0xd3a8c9,0xd3a6af,0xd3a9c9,0xd3a89b,
                0xd3ee9b,0xd3ee9b,0xd3a99b,0xd3a9af,0xd3a8af,0xd3a8c9,0xd3a6af,
                0xd3a9c9,0xd3a89b,0xd3ee9b,0xd3ee9b,0xd3a99b,0xd3a9af,0xd3a9a8}) {
            if (i == gap) {
                new StructuredField(0xd3eeee,0,0,"KEY=01".getBytes(EBCDIC)).write(out);
                new StructuredField(0xd3eeee,0,0,new byte[0]).write(out);
            }
            String hex = switch (id) {
                case 0xd3a6af -> "00000bb80bb80009f6000ce4000000";
                case 0xd3ee9b -> i == 6 || i == 15 ? "2bd304c7009604d3012c" : "04dac1c2";
                default -> "";
            };
            new StructuredField(id,0,0,HexFormat.of().parseHex(hex)).write(out);
            i++;
        }
        return out.toByteArray();
    }

    private static String render(byte[] input) throws IOException {
        var result = new StringWriter();
        new AfpPageReader(new FontResource("SansSerif",EBCDIC,18,java.util.Map.of()))
                .read(new ByteArrayInputStream(input),page -> new SvgRenderer(result).render(page));
        return result.toString();
    }

    @Test void allNineteenGapsPreserveBytesOrderAndOutput() throws IOException {
        String svg = render(example(-1));
        assertTrue(svg.contains("AB"));
        for (int gap=1;gap<=19;gap++) {
            var bytes = example(gap);
            var out = new ByteArrayOutputStream();
            new AfpParser().parse(new ByteArrayInputStream(bytes),new AfpListener() {
                @Override public void field(StructuredField f) {
                    try { f.write(out); } catch (IOException e) { throw new UncheckedIOException(e); }
                }
            });
            assertArrayEquals(bytes,out.toByteArray(),"gap "+gap);
            assertEquals(svg,render(bytes),"gap "+gap);
        }
    }

    @Test void standaloneCodePageAndImages() throws IOException {
        for (int[] ids : new int[][]{{0xd3a887,0xd3a687,0xd3a787,0xd38c87,0xd3a987},
                {0xd3a8fb,0xd3eefb,0xd3eefb,0xd3a9fb}}) {
            var out = new ByteArrayOutputStream();
            for (int id : ids) {
                if (out.size()!=0) new StructuredField(0xd3eeee,0,0,new byte[0]).write(out);
                new StructuredField(id,0,0,new byte[0]).write(out);
            }
            var input = new ByteArrayInputStream(out.toByteArray());
            if (ids.length==5) new AfpParser().parseCodePageResource(input,new AfpListener(){});
            else new AfpParser().parseImage(input,new AfpListener(){});
        }
    }
}
