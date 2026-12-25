package io.github.carstenartur.afp;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IocaJpegTest {
    @Test void decodesStandaloneJpegStream() throws IOException {
        var image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<16;y++) for(int x=0;x<16;x++) image.setRGB(x,y,0xff336699);
        var bytes=new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image,"JPEG",bytes));
        var reader=new IocaImageReader(4096,true);
        IocaParameterReader.read(new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,
                (byte)0x94,9,0,2,(byte)208,2,(byte)208,0,16,0,16,
                (byte)0x95,2,(byte)0x83,1,(byte)0x96,1,24},reader);
        byte[] jpeg=bytes.toByteArray();
        var frame=new ByteArrayOutputStream();
        frame.writeBytes(new byte[]{(byte)0xfe,(byte)0x92,(byte)(jpeg.length>>>8),(byte)jpeg.length});
        frame.writeBytes(jpeg);
        frame.writeBytes(new byte[]{(byte)0x93,0,0x71,0});
        IocaParameterReader.read(frame.toByteArray(),reader);
        var result=reader.finish(10,20);
        assertEquals(256,result.argb().length);
        assertEquals(0x66,(result.argb()[0]>>>8)&255,5);
        assertEquals(10.0,result.x());
        assertEquals(16.0,result.width());
    }
}
