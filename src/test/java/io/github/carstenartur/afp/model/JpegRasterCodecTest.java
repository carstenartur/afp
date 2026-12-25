package io.github.carstenartur.afp.model;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class JpegRasterCodecTest {
    @Test void decodesJdkGeneratedJpegAndChecksDimensions() throws IOException {
        var image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<16;y++) for(int x=0;x<16;x++) image.setRGB(x,y,0xff336699);
        var bytes=new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image,"JPEG",bytes));
        var codec=new JpegRasterCodec();
        var result=codec.decode(bytes.toByteArray(),16,16,256);
        int pixel=result.argb()[0];
        assertEquals(255,pixel>>>24);
        assertEquals(0x33,(pixel>>>16)&255,5);
        assertEquals(0x66,(pixel>>>8)&255,5);
        assertEquals(0x99,pixel&255,5);
        assertThrows(IOException.class,()->codec.decode(bytes.toByteArray(),8,8,256));
        assertThrows(IOException.class,()->codec.decode(bytes.toByteArray(),16,16,255));
        assertThrows(IOException.class,()->codec.decode(new byte[]{1,2},16,16,256));
    }
}
