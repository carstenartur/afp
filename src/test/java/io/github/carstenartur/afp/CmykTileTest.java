package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class CmykTileTest {
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s); }
    private static StructuredField field(int id,String body) {
        return new StructuredField(id,0,0,hex(body));
    }

    private static ImageObjectReader start(boolean preview,int pixels,int bytes,String width) throws IOException {
        var budget=new DocumentBudget(pixels,bytes);
        var reader=preview ? PreviewIndex.image(budget,null)
                : new ImageObjectReader(budget,new IocaImageReader(1000,true));
        reader.field(field(0xd3a8c7,""));
        reader.field(field(0xd3a66b,"034301084b00000bb80bb8094c020000"+width+"000008"));
        reader.field(field(0xd3ac6b,"011700000000000000002d000000000000000000002d0001"));
        reader.field(field(0xd3abfb,"0005030410"));
        reader.field(field(0xd3a6fb,"001770177000100010"));
        reader.field(field(0xd3a9c7,""));
        reader.field(field(0xd3eefb,"70009101fffebb000200008c00b5080000000000000000"
                +"b60900000008000000080295028301960120980504080808089b09000400000008080808"));
        return reader;
    }

    private static void band(ImageObjectReader reader,int number,byte[] data) throws IOException {
        var out=new ByteArrayOutputStream();
        out.writeBytes(hex("fe9c%04x%02x0000".formatted(data.length+3,number)));
        out.writeBytes(data);
        reader.field(new StructuredField(0xd3eefb,0,0,out.toByteArray()));
    }

    private static byte[] jpeg(int sample) throws IOException {
        var image=new BufferedImage(8,8,BufferedImage.TYPE_BYTE_GRAY);
        for (int i=0;i<64;i++) image.getRaster().setSample(i%8,i/8,0,sample);
        var out=new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image,"jpeg",out));
        return out.toByteArray();
    }

    @Test void splitCyanAndBlackBandsWithEmptyMagentaAndYellow() throws IOException {
        for (boolean preview : new boolean[]{true,false}) {
            var reader=start(preview,64,4096,"08");
            byte[] cyan=jpeg(255);
            band(reader,1,java.util.Arrays.copyOf(cyan,7));
            band(reader,1,java.util.Arrays.copyOfRange(cyan,7,cyan.length));
            band(reader,2,new byte[0]);
            band(reader,3,new byte[0]);
            band(reader,4,jpeg(128));
            reader.field(field(0xd3eefb,"8d0093007100"));
            PageModel.Image image=reader.finish();
            assertEquals(8,image.pixelWidth());
            assertEquals(1.92,image.width(),1e-8);
            for (int pixel:image.argb()) assertEquals(0xff007f7f,pixel);
        }
    }

    @Test void rejectsInvalidOrderMissingPlanesAndExcessiveAllocations() throws IOException {
        assertThrows(IOException.class,()->start(false,63,4096,"08"));
        assertThrows(IOException.class,()->start(false,64,4096,"09"));
        var small=start(false,64,3,"08");
        assertThrows(IOException.class,()->band(small,1,jpeg(0)));
        var outOfOrder=start(false,64,4096,"08");
        assertThrows(IOException.class,()->band(outOfOrder,2,new byte[0]));
        var reader=start(false,64,4096,"08");
        band(reader,1,new byte[0]);
        assertThrows(IOException.class,()->band(reader,1,new byte[0]));
        var missing=start(false,64,4096,"08");
        band(missing,1,new byte[0]);
        assertThrows(IOException.class,()->missing.field(field(0xd3eefb,"8d00")));
        var bad=start(false,64,4096,"08");
        band(bad,1,hex("ff00"));
        assertThrows(IOException.class,()->band(bad,2,new byte[0]));
    }
}
