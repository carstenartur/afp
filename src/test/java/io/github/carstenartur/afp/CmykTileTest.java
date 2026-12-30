package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PressPdfTest;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.desktop.CmykPress;
import io.github.carstenartur.document.pdf.PdfRecord;
import io.github.carstenartur.document.pdf.PressPdf;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class CmykTileTest {
    private static byte[] hex(String s) { return HexFormat.of().parseHex(s); }
    private static StructuredField field(int id,String body) {
        return new StructuredField(id,0,0,hex(body));
    }

    private static ImageObjectReader start(boolean preview,int pixels,int bytes,String width) throws IOException {
        var reader=header(preview,pixels,bytes,width);
        reader.field(field(0xd3eefb,"70009101fffebb000200008c00b5080000000000000000"
                +"b60900000008000000080295028301960120980504080808089b09000400000008080808"));
        return reader;
    }

    private static ImageObjectReader header(boolean preview,int pixels,int bytes,String width) throws IOException {
        var budget=new DocumentBudget(pixels,bytes);
        var reader=preview ? PreviewIndex.image(budget,null)
                : new ImageObjectReader(budget,new IocaImageReader(4096,true));
        reader.field(field(0xd3a8c7,""));
        reader.field(field(0xd3a66b,"034301084b00000bb80bb8094c020000"+width+"000008"));
        reader.field(field(0xd3ac6b,"011700000000000000002d000000000000000000002d0001"));
        reader.field(field(0xd3abfb,"0005030410"));
        reader.field(field(0xd3a6fb,"001770177000100010"));
        reader.field(field(0xd3a9c7,""));
        return reader;
    }

    private static void band(ImageObjectReader reader,int number,byte[] data) throws IOException {
        var out=new ByteArrayOutputStream();
        out.writeBytes(hex("fe9c%04x%02x0000".formatted(data.length+3,number)));
        out.writeBytes(data);
        reader.field(new StructuredField(0xd3eefb,0,0,out.toByteArray()));
    }

    private static byte[] jpeg(int sample) throws IOException {
        return jpeg(8,sample);
    }

    private static byte[] jpeg(int width,int sample) throws IOException {
        var image=new BufferedImage(width,8,BufferedImage.TYPE_BYTE_GRAY);
        for (int y=0;y<8;y++) for (int x=0;x<width;x++) image.getRaster().setSample(x,y,0,sample);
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
            for (int ink:image.cmyk()) assertEquals(0xff000080,ink);
        }
    }

    @Test void preservesDistinctBlackSeparationsThroughDocumentJob() throws IOException {
        var reader=start(false,64,4096,"08");
        band(reader,1,jpeg(255));
        band(reader,2,jpeg(64));
        band(reader,3,jpeg(128));
        band(reader,4,jpeg(255));
        reader.field(field(0xd3eefb,"8d0093007100"));
        var image=reader.finish().placed(9,9,36,36);
        assertEquals(0xff000000,image.pixel(0));
        var page=new DocumentPage(new PageModel(72,72,java.util.List.of(image)));
        var press=new CmykPress(
                PressPdfTest.testProfile());
        var settings=new PressPdf.Settings("Run","Test condition",9,3);
        for (boolean vt : new boolean[]{true,false}) {
            var out=new ByteArrayOutputStream();
            var pdf=vt ? press.vt1(out,null,settings,1<<20,java.util.List.of(
                    new PdfRecord(1,1,1,java.util.Map.of())))
                    : press.x4(out,null,settings,1<<20);
            var usage=DocumentJob.run(
                    sink->sink.accept(page),pdf,DocumentJob.Limits.DEFAULT);
            assertEquals(64,usage.imagePixels());
            String content=out.toString(java.nio.charset.StandardCharsets.ISO_8859_1);
            int start=content.indexOf("stream\n",content.indexOf("/ColorSpace /DeviceCMYK"))+7;
            try (var data=new java.io.DataInputStream(new java.util.zip.InflaterInputStream(
                    new java.io.ByteArrayInputStream(out.toByteArray(),start,out.size()-start)))) {
                for (int i=0;i<64;i++) assertEquals(0xff4080ff,data.readInt());
                assertEquals(-1,data.read());
            }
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

    private static byte[] half(int left,boolean black) throws IOException {
        var out=new ByteArrayOutputStream();
        out.writeBytes(hex("8c00b508%08x00000000b609000000040000000802".formatted(left)));
        out.writeBytes(hex("95028301960120980504080808089b09000400000008080808"));
        for (int band=1;band<=4;band++) {
            var data=black && band==4 ? jpeg(4,255) : new byte[0];
            out.writeBytes(hex("fe9c%04x%02x0000".formatted(data.length+3,band)));
            out.writeBytes(data);
        }
        out.writeBytes(hex("8d00"));
        return out.toByteArray();
    }

    private static void send(ImageObjectReader reader,byte[] data) throws IOException {
        // Split a parameter header across IPD fields.
        reader.field(new StructuredField(0xd3eefb,0,0,new byte[]{data[0]}));
        reader.field(new StructuredField(0xd3eefb,0,0,java.util.Arrays.copyOfRange(data,1,data.length)));
    }

    private static byte[] directory(int leftOffset,int rightOffset) {
        var buf=ByteBuffer.allocate(63);
        buf.put(hex("70009101fffebb00360000"));
        for (int x:new int[]{0,8}) buf.putInt(x).putInt(0).putInt(4).putInt(8)
                .put((byte)2).put((byte)0x83).putLong(x==0?leftOffset:rightOffset);
        return buf.array();
    }

    @Test void assemblesReversedDirectoryAndSequentialTiles() throws IOException {
        byte[] left=half(0,false),right=half(8,true);
        for (boolean indexed:new boolean[]{false,true}) for (boolean preview:new boolean[]{false,true}) {
            var reader=header(preview,64,4096,"08");
            send(reader,indexed ? directory(63+right.length,63) : hex("70009101fffebb00020000"));
            send(reader,indexed ? right : left);
            send(reader,indexed ? left : right);
            send(reader,hex("93007100"));
            var image=reader.finish();
            assertEquals(8,image.pixelWidth());
            for (int i=0;i<64;i++) {
                assertEquals(i%8<4?0xffffffff:0xff000000,image.pixel(i));
                assertEquals(i%8<4?0:255,image.ink(i));
            }
        }
    }

    @Test void rejectsGapsOverlapsWrongDirectoryAndUnorderedTiles() throws IOException {
        for (int x:new int[]{2,7,10}) {
            var reader=header(false,64,4096,"08");
            send(reader,hex("70009101fffebb00020000"));
            send(reader,half(0,false));
            assertThrows(IOException.class,()->send(reader,half(x,true)));
        }
        var missing=header(false,64,4096,"08");
        send(missing,hex("70009101fffebb00020000"));
        send(missing,half(0,false));
        assertThrows(IOException.class,()->send(missing,hex("93007100")));
        var reversed=header(false,64,4096,"08");
        send(reversed,hex("70009101fffebb00020000"));
        send(reversed,half(8,true));
        assertThrows(IOException.class,()->send(reversed,half(0,false)));
        var wrong=header(false,64,4096,"08");
        send(wrong,directory(63,200));
        assertThrows(IOException.class,()->send(wrong,half(8,true)));
        var badOffset=header(false,64,4096,"08");
        send(badOffset,directory(64,200));
        assertThrows(IOException.class,()->send(badOffset,half(0,false)));
    }

    @Test void rejectsRgbAndMalformedProfiles() {
        var reader=new AfpPageReader();
        var rgb=java.awt.color.ICC_Profile.getInstance(java.awt.color.ColorSpace.CS_sRGB);
        assertThrows(IOException.class,()->reader.withCmykProfile(rgb.getData()));
        assertThrows(IOException.class,()->reader.withCmykProfile(new byte[64]));
        assertThrows(IOException.class,()->reader.withCmykProfile(ByteBuffer.allocate(132).putInt(132).array()));
    }

    @Test void convertsUsingLocalCmykProfile() throws IOException {
        var path=Path.of(System.getProperty("afp.test.cmyk","/usr/share/color/icc/ghostscript/default_cmyk.icc"));
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(path));
        var profile=Files.readAllBytes(path);
        var transform=new IccCmykTransform(profile);
        var pixels=transform.convert(new byte[][]{{0,-1},{0,0},{0,0},{0,0}},2,1);
        assertEquals(0xff000000,pixels[0]&0xff000000);
        assertNotEquals(pixels[0],pixels[1]);
        assertTrue((pixels[1]>>>16&255)<(pixels[1]&255));
    }

    @Test void conversionBatchesCrossRowsAndHandleOneFinalPixel() throws IOException {
        var path=Path.of(System.getProperty("afp.test.cmyk","/usr/share/color/icc/ghostscript/default_cmyk.icc"));
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(path));
        var transform=new IccCmykTransform(Files.readAllBytes(path));
        byte[][] planes=new byte[4][16385];
        for (int i=0;i<planes[0].length;i++) planes[0][i]=(byte)(i%3*100);
        int[] sample=transform.convert(new byte[][]{{0,100,-56},new byte[3],new byte[3],new byte[3]},3,1);
        int[] pixels=transform.convert(planes,145,113);
        assertEquals(16385,pixels.length);
        for (int i=0;i<pixels.length;i++) assertEquals(sample[i%3],pixels[i]);
    }
}
