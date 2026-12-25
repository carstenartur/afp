package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/** Structural test fixtures, not independently certified AFP documents. */
final class AfpFixtures {
    private AfpFixtures() {}
    record Line(int inline, int baseline, byte[] text) {}
    record Page(int unitsX, int unitsY, int width, int height, List<Line> lines) {
        Page {
            if (unitsX<1 || unitsX>65535 || unitsY<1 || unitsY>65535
                    || width<1 || width>0x7fffff || height<1 || height>0x7fffff)
                throw new IllegalArgumentException("Invalid fixture page geometry");
            lines = List.copyOf(lines);
        }
    }
    static byte[] textPage(List<Line> lines) throws IOException {
        return document(List.of(new Page(3000,3000,2550,3300,lines)));
    }
    static byte[] document(List<Page> pages) throws IOException {
        var out = new ByteArrayOutputStream();
        field(out,0xd3a8a8,new byte[0]);
        for (var page : pages) writePage(out,page);
        field(out,0xd3a9a8,new byte[0]);
        return out.toByteArray();
    }
    private static void writePage(ByteArrayOutputStream out, Page page) throws IOException {
        for (int id : new int[]{0xd3a8af,0xd3a8c9}) field(out,id,new byte[0]);
        var descriptor = new ByteArrayOutputStream();
        descriptor.writeBytes(new byte[]{0,0});
        number(descriptor,page.unitsX(),2);
        number(descriptor,page.unitsY(),2);
        number(descriptor,page.width(),3);
        number(descriptor,page.height(),3);
        descriptor.writeBytes(new byte[3]);
        field(out,0xd3a6af,descriptor.toByteArray());
        for (int id : new int[]{0xd3a9c9,0xd3a89b}) field(out,id,new byte[0]);
        for (var line : page.lines()) {
            if (line.inline()<0 || line.inline()>65535 || line.baseline()<0 || line.baseline()>65535
                    || line.text().length>253) throw new IllegalArgumentException("Invalid fixture line");
            var ptx = new ByteArrayOutputStream();
            ptx.writeBytes(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,(byte)(line.inline()>>>8),(byte)line.inline(),
                    4,(byte)0xd3,(byte)(line.baseline()>>>8),(byte)line.baseline(),(byte)(line.text().length+2),(byte)0xda});
            ptx.writeBytes(line.text());
            field(out,0xd3ee9b,ptx.toByteArray());
        }
        for (int id : new int[]{0xd3a99b,0xd3a9af}) field(out,id,new byte[0]);
    }
    private static void number(ByteArrayOutputStream out,int value,int length) {
        for (int i=length-1;i>=0;i--) out.write(value >>> (8*i));
    }
    private static void field(ByteArrayOutputStream out,int id,byte[] body) throws IOException {
        new StructuredField(id,0,0,body).write(out);
    }
}
