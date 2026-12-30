// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.print.PwgRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class PwgRasterTest {
    private static Page sample() {
        return new Page() {
            public double width() { return 144; }
            public double height() { return 300; }
            public void replay(Canvas canvas) {
                canvas.path(p -> {
                    p.move(0,0);
                    p.line(140,0);
                    p.line(140,300);
                    p.line(0,300);
                    p.close();
                },false,0xff000000,null,null);
                canvas.path(p -> {
                    p.move(141,0);
                    p.line(142,0);
                    p.line(142,300);
                    p.line(141,300);
                    p.close();
                },false,0xffff0000,null,null);
            }
        };
    }

    static byte[] encode(PwgRaster.Color color) throws IOException {
        var out = new ByteArrayOutputStream();
        var job = DocumentJob.run(sink -> { sink.accept(sample()); sink.accept(sample()); },
                new PwgRaster(out,72,color),DocumentJob.Limits.DEFAULT);
        assertEquals(2, job.pages());
        return out.toByteArray();
    }

    @Test void decodeTwoPagesWithRepeatingRowsAcrossBands() throws IOException {
        for (var color : PwgRaster.Color.values()) {
            int components = color == PwgRaster.Color.SRGB ? 3 : 1;
            var input = new DataInputStream(new ByteArrayInputStream(encode(color)));
            assertEquals(0x52615332,input.readInt());
            for (int page = 0; page < 2; page++) {
                var header = ByteBuffer.wrap(input.readNBytes(1796));
                assertEquals("PwgRaster",new String(header.array(),0,9,StandardCharsets.US_ASCII));
                assertEquals(72,header.getInt(276));
                assertEquals(72,header.getInt(280));
                assertEquals(144,header.getInt(372));
                assertEquals(300,header.getInt(376));
                assertEquals(components*8,header.getInt(388));
                assertEquals(components*144,header.getInt(392));
                assertEquals(components == 3 ? 19 : 18,header.getInt(400));
                assertEquals(components,header.getInt(420));
                assertEquals(1,header.getInt(456));
                assertEquals(1,header.getInt(460));
                for (int repeat : new int[]{256,44}) {
                    assertEquals(repeat,input.readUnsignedByte()+1);
                    var row = new ByteArrayOutputStream();
                    while (row.size() < components*144) {
                        int op = input.readUnsignedByte();
                        if (op < 128) {
                            byte[] pixel = input.readNBytes(components);
                            assertEquals(components,pixel.length);
                            for (int i=0; i<=op; ++i) row.write(pixel);
                        } else {
                            assertTrue(op > 128);
                            int length = (257-op)*components;
                            byte[] values = input.readNBytes(length);
                            assertEquals(length,values.length);
                            row.write(values);
                        }
                    }
                    assertEquals(144*components,row.size());
                    byte[] pixels = row.toByteArray();
                    for (int i=0; i<140*components; ++i) assertEquals(0,pixels[i]);
                    assertEquals(255,Byte.toUnsignedInt(pixels[140*components]));
                    if (components == 3) {
                        assertEquals(255,Byte.toUnsignedInt(pixels[141*3]));
                        assertEquals(0,pixels[141*3+1]);
                        assertEquals(0,pixels[141*3+2]);
                    } else assertEquals(127,Byte.toUnsignedInt(pixels[141]));
                    assertEquals(255,Byte.toUnsignedInt(pixels[pixels.length-1]));
                }
            }
            assertEquals(-1,input.read());
        }
    }

    @Test void refusesTooSmallBandAndEmptyJob() {
        var out = new ByteArrayOutputStream();
        var target = new PwgRaster(out,300,PwgRaster.Color.SRGB);
        assertThrows(IllegalArgumentException.class, () -> new PwgRaster(out,-1,PwgRaster.Color.SRGB));
        assertThrows(IOException.class, () -> DocumentJob.run(sink -> sink.accept(sample()),
                target,new DocumentJob.Limits(2,100,100,4)));
        assertThrows(IOException.class, () -> DocumentJob.run(sink -> {},new PwgRaster(out,300,
                PwgRaster.Color.SGRAY),DocumentJob.Limits.DEFAULT));
    }
}
