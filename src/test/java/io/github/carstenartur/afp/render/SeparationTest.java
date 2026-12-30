// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.render;

import static io.github.carstenartur.afp.render.PressPdfTest.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.desktop.CmykPress;
import io.github.carstenartur.document.desktop.SrgbProfile;
import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.document.pdf.PdfRecord;
import io.github.carstenartur.document.raster.RasterPage;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.InflaterInputStream;
import org.junit.jupiter.api.Test;

class SeparationTest {
    private static final int BLACK = 0xff000000;

    private static PdfDocument target(boolean variable, ByteArrayOutputStream out, byte[] font) throws IOException {
        var press = new CmykPress(testProfile());
        return variable ? press.vt1(out, font, SETTINGS, 8 << 20, List.of(new PdfRecord(1,1,1,Map.of())))
                : press.x4(out, font, SETTINGS, 8 << 20);
    }

    @Test void deviceInksSurviveBudgetAndSymbolCachesEvenForIdenticalBlackPreviews() throws IOException {
        for (boolean vt : new boolean[]{true,false}) {
            var out = new ByteArrayOutputStream();
            Page.Shape shape = p -> { p.move(0,0); p.line(10,10); p.line(10,0); p.close(); };
            Page page = page(c -> {
                c.path(shape,false,BLACK,BLACK,new Page.Stroke(1,0,0,10,List.of(),0),0xff0000ff,0xffff00ff);
                c.symbol(shape,3,shape,false,BLACK,0xff00ffff);
                c.symbol(shape,3,shape,false,BLACK,0x000000ff);
                c.shade(new Page.Gradient(List.of(0.,0.,100.,0.),List.of(
                        new Page.Stop(0,0,0,0,0x00ffffff),new Page.Stop(.5,0,0,0,0x000000ff),
                        new Page.Stop(1,0,0,0,0xffffffff)),true,true));
            });
            DocumentJob.run(s -> s.accept(page),target(vt,out,null),DocumentJob.Limits.DEFAULT);
            var pdf = out.toString(StandardCharsets.ISO_8859_1);
            assertTrue(pdf.contains("1 0 0 1 k\n1 1 0 1 K\n"));
            assertTrue(pdf.contains("1 0 1 1 k\n"));
            assertTrue(pdf.contains("0 0 0 1 k\n"));
            assertTrue(pdf.contains("/ShadingType 2 /ColorSpace /DeviceCMYK"));
            assertTrue(pdf.contains("/C0 [0 1 1 1] /C1 [0 0 0 1]"));
            assertTrue(pdf.contains("/C0 [0 0 0 1] /C1 [1 1 1 1]"));
        }
    }

    @Test void arbitraryTextInksRoundTripToTheSameBytes() throws IOException {
        Path ttf = Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(ttf));
        for (boolean vt : new boolean[]{true,false}) {
            var out = new ByteArrayOutputStream();
            var page = page(c -> {
                for (int i=0;i<256;i++)
                    c.text("Default","K",10,8,10,BLACK,i<<24 | (255-i)<<16 | i<<8 | 255);
            });
            DocumentJob.run(s -> s.accept(page),target(vt,out,Files.readAllBytes(ttf)),DocumentJob.Limits.DEFAULT);
            var text = out.toString(StandardCharsets.ISO_8859_1);
            int i = 0;
            for (String line : text.lines().filter(line -> line.endsWith(" k")).toList()) {
                int ink = 0;
                for (String value : line.substring(0,line.length()-2).split(" "))
                    ink = (ink<<8) | (int)Math.round(255*Double.parseDouble(value));
                assertEquals(i<<24 | (255-i)<<16 | i<<8 | 255,ink);
                i++;
            }
            assertEquals(256,i);
        }
    }

    @Test void immutableNativeRasterRetainsCoverageAndChannelsAcrossChunks() throws IOException {
        int n = 16385;
        int[] preview = new int[n], inks = new int[n];
        Arrays.fill(preview, BLACK);
        preview[1] = 0x7f000000;
        for (int i=0;i<n;i++) inks[i] = i * 0x13579bdf;
        var image = new PageModel.Image(0,0,70,12,n,1,preview,null,inks);
        var placed = image.placed(10,10,105,20);
        assertSame(image.samples(),placed.samples());
        inks[0] = 1;
        image.cmyk()[0] = 1;
        image.argb()[1] = BLACK;
        assertEquals(0,placed.ink(0));
        assertEquals(127,placed.alpha(1));
        var page = new DocumentPage(new PageModel(144,72,List.of(placed)));
        var out = new ByteArrayOutputStream();
        var usage = DocumentJob.run(s -> s.accept(page),target(false,out,null),DocumentJob.Limits.DEFAULT);
        assertEquals(n,usage.imagePixels());
        String pdf = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(pdf.contains("/DeviceCMYK /SMask "));
        int start = pdf.indexOf("stream\n",pdf.indexOf("/ColorSpace /DeviceCMYK"))+7;
        try (var raw = new DataInputStream(new InflaterInputStream(
                new ByteArrayInputStream(out.toByteArray(),start,out.size()-start)))) {
            for (int i=0;i<n;i++) assertEquals(i*0x13579bdf,raw.readInt());
            assertEquals(-1,raw.read());
        }
        assertThrows(IOException.class, () -> DocumentJob.run(s -> s.accept(page),
                target(true,new ByteArrayOutputStream(),null),new DocumentJob.Limits(1,200,n-1,1024)));
    }

    @Test void neverRelabelAnExplicitSourceProfileOrMixGradientSpaces() throws IOException {
        var data = testProfile();
        data[26] = 1;
        var profile = new Page.CmykProfile(data);
        data[26] = 0;
        var image = new PageModel.Image(0,0,12,12,1,1,new int[]{BLACK},null,new int[]{255},profile);
        var page = new DocumentPage(new PageModel(144,72,List.of(image)));
        for (boolean vt : new boolean[]{true,false}) {
            var pdf = target(vt,new ByteArrayOutputStream(),null);
            assertThrows(IOException.class, () -> pdf.accept(page));
            assertThrows(IllegalStateException.class,pdf::finish);
            var mixed = target(vt,new ByteArrayOutputStream(),null);
            assertThrows(IOException.class, () -> mixed.accept(page(c -> c.shade(new Page.Gradient(
                    List.of(0.,0.,10.,0.),List.of(new Page.Stop(0,0,0,0,255),
                            new Page.Stop(1,1,1,1)),true,true)))));
        }
    }

    @Test void displayAndBandedTargetsRetainPreviewWithoutAnInkConversion() throws IOException {
        int[] inks = {0xff000000,0x00ff0000,0x0000ff00,0x000000ff};
        int[] expected = {0xff00ffff,0xffff00ff,0xffffff00,BLACK};
        var image = new PageModel.Image(0,0,2,2,2,2,null,null,inks);
        assertArrayEquals(expected,image.argb());
        var page = new DocumentPage(new PageModel(2,2,List.of(image)));
        RasterPage.renderBands(page,2,2,1,(row,count,pixels) -> {
            assertEquals(1,count);
            assertArrayEquals(Arrays.copyOfRange(expected,row*2,row*2+2),Arrays.copyOf(pixels,2));
        });
        var out = new ByteArrayOutputStream();
        var pdf = new PdfDocument(out,null);
        pdf.accept(page);
        pdf.finish();
        var bytes = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(bytes.contains("/ColorSpace /DeviceRGB"));
        assertFalse(bytes.contains("/DeviceCMYK"));
    }

    @Test void rgbShadingUsesCompleteSrgbMatrixProfile() throws IOException {
        var out = new ByteArrayOutputStream();
        var pdf = target(false,out,null);
        pdf.accept(page(c -> c.shade(new Page.Gradient(List.of(0.,0.,100.,0.),
                List.of(new Page.Stop(0,1,0,0),new Page.Stop(1,0,1,0)),true,true))));
        pdf.finish();
        byte[] all = out.toByteArray();
        String text = out.toString(StandardCharsets.ISO_8859_1);
        int start = text.indexOf("stream\n",text.indexOf("/N 3"))+7;
        byte[] srgb = Arrays.copyOfRange(all,start,start+ByteBuffer.wrap(all).getInt(start));
        assertNotNull(ICC_Profile.getInstance(SrgbProfile.verified(srgb)).getData(ICC_Profile.icSigCopyrightTag));
    }
}
