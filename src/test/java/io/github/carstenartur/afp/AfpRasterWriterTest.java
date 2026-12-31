// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpRasterWriter.Compression.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.model.DocumentBudget;
import java.awt.Transparency;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AfpRasterWriterTest {
    private final ByteArrayOutputStream output=new ByteArrayOutputStream();
    private final AfpRasterWriter writer=new AfpRasterWriter(output);

    private List<PageModel> decode() throws IOException {
        var bytes=output.toByteArray();
        AfpScanner.scan(new ByteArrayInputStream(bytes),AfpScanner.Mode.STRICT,e->{},warning->fail(warning.toString()));
        var pages=new ArrayList<PageModel>();
        new AfpPageReader().read(new ByteArrayInputStream(bytes),pages::add);
        return pages;
    }

    private static PageModel.Image image(PageModel page,int n) {
        return assertInstanceOf(PageModel.Image.class,page.marks().get(n));
    }

    @Test void streamsWholeBandsAndResetsPositionOnEachPage() throws IOException {
        var band=new BufferedImage(257,128,BufferedImage.TYPE_INT_RGB);
        band.setRGB(256,127,0xff001122);
        writer.begin();
        writer.startPage(257,129,144);
        writer.band(band,0,NONE,1);
        assertTrue(output.size()>3*257*128);
        var last=band.getSubimage(0,127,257,1);
        writer.band(last,128,NONE,1);
        writer.endPage();
        writer.startPage(257,1,72);
        writer.band(last,0,NONE,1);
        writer.endPage();
        writer.finish();
        var pages=decode();
        assertEquals(2,pages.size());
        assertEquals(64.5,pages.getFirst().height());
        assertEquals(64,image(pages.getFirst(),1).y());
        assertEquals(0xff001122,image(pages.getFirst(),1).pixel(256));
        assertEquals(0,image(pages.getLast(),0).y());
        assertEquals(257,pages.getLast().width());
    }

    @Test void rejectsGapsAndIncompleteJobs() throws IOException {
        assertThrows(IOException.class,writer::finish);
        writer.begin();
        assertThrows(IOException.class,writer::begin);
        assertThrows(IOException.class,writer::finish);
        assertThrows(IOException.class,()->writer.startPage(2,2,0));
        writer.startPage(2,2,72);
        var row=new BufferedImage(2,1,BufferedImage.TYPE_INT_RGB);
        assertThrows(IOException.class,()->writer.band(row,1,NONE,1));
        writer.band(row,0,NONE,1);
        assertThrows(IOException.class,()->writer.band(row,0,NONE,1));
        assertThrows(IOException.class,writer::endPage);
        assertThrows(IOException.class,writer::finish);
        writer.band(row,1,NONE,1);
        writer.endPage();
        writer.finish();
        assertThrows(IOException.class,writer::finish);
    }

    private void write(BufferedImage input,AfpRasterWriter.Compression compression) throws IOException {
        writer.startPage(input.getWidth(),input.getHeight(),300);
        writer.band(input,0,compression,1);
        writer.endPage();
    }

    @Test void oddWidthMonochromeRowsSurviveRawAndSingleGroupFourStrips() throws IOException {
        var input=new BufferedImage(2003,111,BufferedImage.TYPE_BYTE_BINARY);
        for (int y=0;y<input.getHeight();y++) for (int x=0;x<input.getWidth();x++)
            input.setRGB(x,y,((x*13+y*7)%29<6) ? 0xffffffff : 0xff000000);
        writer.begin();
        write(input,NONE);
        write(input,CCITT_T6);
        writer.finish();
        var expected=input.getRGB(0,0,input.getWidth(),input.getHeight(),null,0,input.getWidth());
        for (var page:decode()) assertArrayEquals(expected,image(page,0).argb());
    }

    @Test void numericGrayAndLossyColorAreNotConfusedWithAlpha() throws IOException {
        var gray=new BufferedImage(65,24,BufferedImage.TYPE_BYTE_GRAY);
        var rgb=new BufferedImage(65,24,BufferedImage.TYPE_INT_RGB);
        for (int y=0;y<24;y++) for (int x=0;x<65;x++) {
            gray.getRaster().setSample(x,y,0,91);
            rgb.setRGB(x,y,0xff669933);
        }
        writer.begin();
        write(gray,NONE);
        write(gray,JPEG);
        write(rgb,JPEG);
        writer.finish();
        var pages=decode();
        assertEquals(0xff5b5b5b,image(pages.get(0),0).pixel(0));
        assertEquals(91,image(pages.get(1),0).pixel(0)&255,3);
        int color=image(pages.get(2),0).pixel(23);
        assertEquals(102,(color>>>16)&255,3);
        assertEquals(153,(color>>>8)&255,3);
        assertEquals(51,color&255,3);
    }

    @SuppressWarnings("serial")
    private static final class InkSpace extends ColorSpace {
        InkSpace() { super(TYPE_CMYK,4); }
        @Override public float[] fromCIEXYZ(float[] input) { throw new AssertionError(); }
        @Override public float[] toCIEXYZ(float[] input) { throw new AssertionError(); }
        @Override public float[] fromRGB(float[] input) { throw new AssertionError(); }
        @Override public float[] toRGB(float[] input) { throw new AssertionError(); }
    }

    @Test void tiledRawCmykRetainsInkEvenUnderSolidBlack() throws IOException {
        var colors=new ComponentColorModel(new InkSpace(),false,false,Transparency.OPAQUE,DataBuffer.TYPE_BYTE);
        var input=new BufferedImage(colors,colors.createCompatibleWritableRaster(251,127),false,null);
        var samples=new int[]{0,0,0,255};
        for (int y=0;y<127;y++) for (int x=0;x<251;x++) {
            samples[0]=x;
            samples[1]=y;
            samples[2]=250-x;
            input.getRaster().setPixel(x,y,samples);
        }
        writer.begin();
        write(input,NONE);
        writer.finish();
        int[] inks=image(decode().getFirst(),0).cmyk();
        for (int y=0;y<127;y++) for (int x=0;x<251;x++)
            assertEquals((x<<24)|(y<<16)|((250-x)<<8)|255,inks[y*251+x]);
    }

    @Test void rejectBadSizesAndPixelFormatsBeforeStartingTheBand() throws IOException {
        writer.begin();
        writer.startPage(2,1,72);
        int start=output.size();
        var rgb=new BufferedImage(2,1,BufferedImage.TYPE_INT_RGB);
        var mono=new BufferedImage(2,1,BufferedImage.TYPE_BYTE_BINARY);
        var alpha=new BufferedImage(2,1,BufferedImage.TYPE_INT_ARGB);
        assertThrows(IOException.class,()->writer.band(rgb,0,CCITT_T6,1));
        assertThrows(IOException.class,()->writer.band(mono,0,JPEG,1));
        assertThrows(IOException.class,()->writer.band(rgb,0,JPEG,Float.NaN));
        assertThrows(IOException.class,()->writer.band(alpha,0,NONE,1));
        assertEquals(start,output.size());
        writer.band(mono,0,CCITT_T6,1);
        writer.endPage();
        writer.finish();
        assertEquals(0xff000000,image(decode().getFirst(),0).pixel(0));
    }

    private static CmykTile rawTile() throws IOException {
        var tile=new CmykTile(3,1,new DocumentBudget(3,12),true);
        tile.accept(0x95,new byte[]{3,1});
        tile.accept(0x96,new byte[]{32});
        tile.accept(0x98,new byte[]{4,8,8,8,8});
        tile.accept(0x9b,new byte[]{0,4,0,0,0,8,8,8,8});
        return tile;
    }

    @Test void rawCmykRejectsShortAndOversizedPlanes() throws IOException {
        var shortBand=rawTile();
        shortBand.accept(0xfe9c,new byte[]{1,0,0,13,16});
        assertThrows(IOException.class,()->shortBand.accept(0xfe9c,new byte[]{2,0,0}));
        var longBand=rawTile();
        longBand.accept(0xfe9c,new byte[]{1,0,0,13,16});
        assertThrows(IOException.class,()->longBand.accept(0xfe9c,new byte[]{1,0,0,17,18}));
    }
}
