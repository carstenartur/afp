package io.github.carstenartur.afp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/** Structural test fixtures, not independently certified AFP documents. */
final class AfpFixtures {
    private AfpFixtures() {}
    record Line(int inline, int baseline, byte[] text) {}
    static byte[] textPage(List<Line> lines) throws IOException {
        var out = new ByteArrayOutputStream();
        for (int id : new int[]{0xd3a8a8,0xd3a8af,0xd3a8c9}) field(out,id,new byte[0]);
        field(out,0xd3a6af,new byte[]{0,0,0x0b,(byte)0xb8,0x0b,(byte)0xb8,0,0x09,(byte)0xf6,0,0x0c,(byte)0xe4,0,0,0});
        for (int id : new int[]{0xd3a9c9,0xd3a89b}) field(out,id,new byte[0]);
        for (var line : lines) {
            if (line.inline()<0 || line.inline()>65535 || line.baseline()<0 || line.baseline()>65535
                    || line.text().length>253) throw new IllegalArgumentException("Invalid fixture line");
            var ptx = new ByteArrayOutputStream();
            ptx.writeBytes(new byte[]{0x2b,(byte)0xd3,4,(byte)0xc7,(byte)(line.inline()>>>8),(byte)line.inline(),
                    4,(byte)0xd3,(byte)(line.baseline()>>>8),(byte)line.baseline(),(byte)(line.text().length+2),(byte)0xda});
            ptx.writeBytes(line.text());
            field(out,0xd3ee9b,ptx.toByteArray());
        }
        for (int id : new int[]{0xd3a99b,0xd3a9af,0xd3a9a8}) field(out,id,new byte[0]);
        return out.toByteArray();
    }
    private static void field(ByteArrayOutputStream out,int id,byte[] body) throws IOException {
        new StructuredField(id,0,0,body).write(out);
    }
}
