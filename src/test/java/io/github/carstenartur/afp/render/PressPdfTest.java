// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp.render;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.pdf.PressPdf;
import io.github.carstenartur.document.desktop.CmykPress;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;

public class PressPdfTest {
    static final PressPdf.Settings SETTINGS = new PressPdf.Settings("Run <A> & B München", "Press #7", 9, 3);

    @FunctionalInterface interface Draw { void draw(Page.Canvas c) throws IOException; }

    static Page page(Draw draw) {
        return new Page() {
            public double width() { return 144; }
            public double height() { return 72; }
            public void replay(Canvas canvas) throws IOException { draw.draw(canvas); }
        };
    }

    // Synthetic ICC v2 output device for CI. Both directions use 2^N nodes.
    // Test serialization and 3->4 channel conversion only, never production colors.
    public static byte[] testProfile() {
        var b = ByteBuffer.allocate(8192);
        b.position(8);
        b.putInt(0x02100000).putInt(ICC_Profile.icSigOutputClass).putInt(ICC_Profile.icSigCmykData)
            .putInt(ICC_Profile.icSigLabData);
        b.position(36).putInt(0x61637370);
        b.position(68).putInt(63190).putInt(65536).putInt(54061);
        b.position(24).putShort((short)2026).putShort((short)1).putShort((short)1);
        String[] tags={"A2B0","B2A0","wtpt","desc","cprt","gamt","A2B1","B2A1","A2B2","B2A2"};
        b.position(128).putInt(tags.length);
        b.position(132+12*tags.length);
        for (int tag = 0; tag < tags.length; tag++) {
            int index=132+12*tag;
            b.put(index,tags[tag].getBytes(StandardCharsets.US_ASCII));
            if (tag>=6) {
                // All test intents share the same two LUTs.
                b.putLong(index+4,b.getLong(136+(tag%2)*12));
                continue;
            }
            int start = b.position();
            if (tag == 2) {
                b.putInt(0x58595a20).putInt(0).putInt(63190).putInt(65536).putInt(54061);
            } else if (tag == 3) {
                b.putInt(0x64657363).putInt(0).putInt(5).putInt(0x54657374).put((byte)0);
                b.position(b.position()+78);
            } else if (tag == 4) {
                b.putInt(0x74657874).putInt(0).putInt(0x4d495400);
            } else {
                int inputs = tag == 0 ? 4 : 3, outputs = tag == 5 ? 1 : 7 - inputs;
                b.putInt(0x6d667431).putInt(0).put((byte) inputs).put((byte) outputs).put((byte) 2).put((byte) 0);
                for (int i = 0; i < 9; i++) b.putInt(i % 4 == 0 ? 65536 : 0);
                for (int i = 0; i < inputs * 256; i++) b.put((byte) i);
                for (int i = 0; i < (1 << inputs); i++) {
                    if (tag == 5) b.put((byte)0);
                    else if (inputs == 4) b.put((byte) ((i & 1) == 0 ? 255 : 0)).putShort((short) 0x8080);
                    else b.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) (i < 4 ? 255 : 0));
                }
                for (int i = 0; i < outputs * 256; i++) b.put((byte) i);
            }
            b.putInt(index + 4, start).putInt(index + 8, b.position() - start);
            b.position((b.position()+3)&~3);
        }
        b.putInt(0, b.position());
        return java.util.Arrays.copyOf(b.array(), b.position());
    }

    @Test
    void refusesIncompleteOutputProfilesEvenIfThePreviewTransformWorks() {
        for (int i : new int[]{3,4,5,6,7,8,9}) {
            byte[] profile=testProfile();
            profile[132+12*i]='?';
            assertThrows(IllegalArgumentException.class, () -> new CmykPress(profile));
        }
        byte[] truncated=testProfile();
        ByteBuffer.wrap(truncated).putInt(132+5*12+8,32);
        assertThrows(IllegalArgumentException.class, () -> new CmykPress(truncated));
        byte[] channels=testProfile();
        channels[ByteBuffer.wrap(channels).getInt(136+5*12)+9]=4;
        assertThrows(IllegalArgumentException.class, () -> new CmykPress(channels));
    }

    @Test
    void refusesWrongDeviceAndInvalidGeometry() throws Exception {
        var out = new ByteArrayOutputStream();
        byte[] rgb = ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData();
        assertThrows(IllegalArgumentException.class, () -> new CmykPress(rgb).x4(out, null, SETTINGS, 1 << 20));
        byte[] future = testProfile();
        future[8] = 4;
        future[9] = 0x30;
        assertThrows(IllegalArgumentException.class, () -> new CmykPress(future));
        var truncated = java.util.Arrays.copyOf(testProfile(), 132);
        assertThrows(IllegalArgumentException.class, () -> new CmykPress(truncated).x4(out, null, SETTINGS, 1 << 20));
        assertEquals(0, out.size());
        assertThrows(IllegalArgumentException.class, () -> new PressPdf.Settings("T", "", 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PressPdf.Settings("T", "Condition", 1, 2));
        var large = new PressPdf.Settings("T", "Condition", 36, 0);
        var pdf = new CmykPress(testProfile()).x4(out, null, large, 1 << 20);
        assertThrows(IOException.class, () -> pdf.accept(page(c -> {})));
        assertThrows(IllegalStateException.class, pdf::finish);
    }

    @Test
    void embedsPrintingConditionAndUsesCmykForGraphicsAndRaster() throws Exception {
        var out = new ByteArrayOutputStream();
        byte[] profile = testProfile();
        var pdf = new CmykPress(profile).x4(out, null, SETTINGS, 1 << 20);
        byte[] saved = profile.clone();
        profile[0] = 1;
        pdf.accept(page(c -> {
            c.path(p -> { p.move(0, 0); p.line(20, 20); }, false, 0xff000000, 0xffffffff,
                    new Page.Stroke(1, 0, 0, 10, List.of(), 0));
            c.pixels(2, 1, new int[] {0xff000000, 0x80ffffff});
        }));
        pdf.finish();
        var s = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(s.startsWith("%PDF-1.6"));
        assertTrue(s.contains("/S /GTS_PDFX"));
        assertTrue(s.contains("/Trapped /False"));
        assertTrue(s.substring(s.lastIndexOf("trailer")).contains("/Info "));
        assertTrue(s.contains("pdf:Trapped=\"False\""));
        assertTrue(s.contains("/N 4"));
        assertTrue(s.contains(new String(saved, StandardCharsets.ISO_8859_1)));
        assertTrue(s.contains("/TrimBox [9 9 135 63]"));
        assertTrue(s.contains("/BleedBox [6 6 138 66]"));
        assertTrue(s.contains("/ColorSpace /DeviceCMYK"));
        assertTrue(s.contains("/SMask "));
        assertTrue(s.contains("/CS /DeviceCMYK"));
        assertTrue(s.contains("0 0 0 1 k\n"));
        assertTrue(s.contains("0 0 0 0 K\n"));
        assertFalse(s.contains("pdfaid:"));
        assertFalse(s.contains("pdfvtid:"));
        assertTrue(s.contains("/ID [<"));
        assertFalse(s.contains("/DeviceRGB"));
        String xml = s.substring(s.indexOf("<x:xmpmeta"), s.indexOf("</x:xmpmeta>") + 12);
        var factory = DocumentBuilderFactory.newNSInstance();
        factory.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var xmp = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals(SETTINGS.title(), xmp.getElementsByTagNameNS("*", "li").item(0).getTextContent());
        assertTrue(xml.contains("pdfxid:GTS_PDFXVersion=\"PDF/X-4\""));
        assertTrue(xml.contains("xmpMM:VersionID="));
    }

    @Test
    void preservesChannelOrderAcrossAnIccBatchBoundary() throws Exception {
        var out = new ByteArrayOutputStream();
        var pdf = new CmykPress(testProfile()).x4(out, null, SETTINGS, 1 << 20);
        int[] pixels = new int[145 * 113];
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 2 == 0 ? 0xff000000 : 0xffffffff;
        pdf.accept(page(c -> c.pixels(145, 113, pixels)));
        pdf.finish();
        var s = out.toString(StandardCharsets.ISO_8859_1);
        int start = s.indexOf("stream\n", s.indexOf("/ColorSpace /DeviceCMYK")) + 7;
        byte[] raw = out.toByteArray();
        try (var data = new java.util.zip.InflaterInputStream(
                new ByteArrayInputStream(raw, start, raw.length - start))) {
            byte[] ink = data.readNBytes(4 * pixels.length + 1);
            assertEquals(4 * pixels.length, ink.length);
            var buffer = ByteBuffer.wrap(ink);
            for (int i = 0; i < pixels.length; i++)
                assertEquals(i % 2 == 0 ? 255 : 0, buffer.getInt());
        }
    }

    @Test
    void splitsLongCidStringsOnGlyphBoundaries() throws Exception {
        var ttf = Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(ttf));
        var out = new ByteArrayOutputStream();
        var pdf = new CmykPress(testProfile()).x4(out,Files.readAllBytes(ttf),SETTINGS,8 << 20);
        pdf.accept(page(c -> c.text("Default","A".repeat(16384),1,0,20,0xff000000)));
        pdf.finish();
        assertTrue(out.toString(StandardCharsets.ISO_8859_1).contains("> Tj <0001> Tj ET"));
    }

    @Test
    void colorsImagesJpegAndGradientsAndEmbedsFont() throws Exception {
        var path = Path.of(System.getProperty("afp.test.press", "target/test-press.icc"));
        var ttf = Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(ttf));
        byte[] profile = Files.isRegularFile(path) ? Files.readAllBytes(path) : testProfile();
        var out = new ByteArrayOutputStream();
        var pdf = new CmykPress(profile).x4(out, Files.readAllBytes(ttf), SETTINGS, 8 << 20);
        var jpeg = new ByteArrayOutputStream();
        var image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        image.setRGB(1, 1, 0xffff3344);
        assertTrue(ImageIO.write(image, "JPEG", jpeg));
        pdf.accept(page(c -> {
            c.shade(new Page.Gradient(List.of(0., 0., 72., 0.), List.of(
                    new Page.Stop(0, 1, 0, 0), new Page.Stop(1, 0, 1, 0)), true, true));
            c.jpeg(image, 8, 8, jpeg::toByteArray);
            c.text("Default", "Press", 10, 12, 24, 0xff221133);
        }));
        pdf.finish();
        var s = out.toString(StandardCharsets.ISO_8859_1);
        assertTrue(s.contains("/FontFile2 "));
        assertTrue(s.contains("/ShadingType 2"));
        assertTrue(s.contains("[/ICCBased "));
        assertTrue(s.contains("/DeviceCMYK"));
        assertFalse(s.contains("/DeviceRGB"));
        assertFalse(s.contains("/DCTDecode"));
    }
}
