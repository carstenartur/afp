package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.Java2DRenderer;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.SvgRenderer;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class ColorGlyphTest {
    private static UnicodeFace face(String fixture,int angle,DocumentLimits limits) throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean("afp.test.harfBuzz"));
        var path=fixture.equals("emoji")?Path.of("/usr/share/fonts/truetype/noto/NotoColorEmoji.ttf")
                :Path.of("target",fixture+".ttf");
        var library=FontLibrary.load(List.of(path),DocumentLimits.DEFAULT);
        return new UnicodeFace(List.of(library.single()),12,angle,limits.newBudget(),new OpenTypeLanguage(0,0,true));
    }

    private static PageModel.Image image(String fixture,int code) throws IOException {
        return assertInstanceOf(PageModel.Image.class,face(fixture,0,DocumentLimits.DEFAULT).resolve(code,null).mask());
    }

    private static int pixel(PageModel.Image im,double x,double y) {
        return im.argb()[(int)(y*im.pixelHeight())*im.pixelWidth()+(int)(x*im.pixelWidth())];
    }

    @Test void linearRadialAndSweep() throws IOException {
        var linear=image("gradients",'A');
        assertTrue(linear.vector().svg().contains("<linearGradient"));
        assertEquals(4.8,linear.width(),0.001);
        assertEquals(-8.4,linear.y(),0.001);
        assertTrue((pixel(linear,.05,.5)&255)<30);
        assertTrue((pixel(linear,.95,.5)&255)>220);
        var radial=image("gradients",'B');
        assertTrue(radial.vector().svg().contains("<radialGradient"));
        assertTrue((pixel(radial,.5,.5)&255)<30);
        assertTrue((pixel(radial,.5,.05)&255)>220);
        var sweep=image("paint",'A');
        assertEquals(720,sweep.vector().svg().split("Z' fill=").length-1);
        assertEquals(64,pixel(sweep,.5,.1)&255,10);
        assertEquals(191,pixel(sweep,.5,.9)&255,10);
    }

    @Test void multiplyOnlyInsideSourceClip() throws IOException {
        var paint=image("paint",'B');
        var linear=image("gradients",'A');
        assertTrue(paint.vector().svg().contains("mix-blend-mode:multiply"));
        assertFalse(paint.vector().svg().contains("data:image/png"));
        int outside=pixel(paint,.25,.1),inside=pixel(paint,.25,.5);
        assertEquals(pixel(linear,.25,.1),outside);
        assertEquals(0,(inside>>16)&255);
        assertEquals(outside&255,inside&255);
    }

    @Test void svgDocumentSelectsEachGlyphAndKeepsLayerOrder() throws IOException {
        var font=face("svg",0,DocumentLimits.DEFAULT);
        var bytes="AB".getBytes(StandardCharsets.UTF_16BE);
        var run=font.shape(bytes,0,4,null).glyph();
        assertEquals(12,run.advance(),0.001);
        var first=assertInstanceOf(PageModel.Image.class,run.mask());
        var next=assertInstanceOf(PageModel.Image.class,run.overlays().getFirst());
        assertEquals(0xff00ff00,pixel(first,.5,.5));
        assertEquals(0xff0000ff,pixel(next,.5,.5));
        assertEquals(6,next.x(),0.001);
        var text=new PtocaTextInterpreter(null,1,1);
        text.nativeFonts(Map.of(1,font),DocumentLimits.DEFAULT.newBudget());
        text.selectFont(1);
        text.absoluteInline(1);
        text.absoluteBaseline(10);
        text.complexText(0,4,1,0,bytes);
        var page=new PageModel(16,12,text.resolvedMarks());
        var out=new StringWriter();
        new SvgRenderer(out).render(page);
        assertEquals(2,out.toString().split(java.util.regex.Pattern.quote("data:image/svg+xml;base64,")).length-1);
        assertFalse(out.toString().contains("glyph1"));
        var target=new BufferedImage(16,12,BufferedImage.TYPE_INT_ARGB);
        var g=target.createGraphics();
        try { new Java2DRenderer(g).render(page); } finally { g.dispose(); }
        assertEquals(0xff00ff00,target.getRGB(3,5));
        assertEquals(0xff0000ff,target.getRGB(9,7));
    }

    @Test void strikesAndRotations() throws IOException {
        var bitmap=image("bitmap",'A');
        assertEquals(4,bitmap.pixelWidth());
        assertEquals(6,bitmap.pixelHeight());
        assertEquals(0xffff8000,pixel(bitmap,.5,.5));
        assertEquals(-6,bitmap.y(),.001);
        assertEquals(7.2,bitmap.height(),.001);
        var rotated=assertInstanceOf(PageModel.Image.class,face("bitmap",270,DocumentLimits.DEFAULT).resolve('A',null).mask());
        assertEquals(6,rotated.pixelWidth());
        assertEquals(4,rotated.pixelHeight());
        var emoji=image("emoji",0x1f600);
        assertTrue(Arrays.stream(emoji.argb()).distinct().count()>10);
        assertTrue(Arrays.stream(emoji.argb()).anyMatch(p->(p>>>24)==0));
    }

    @Test void encodedAndRawStrikes() throws IOException {
        for (String name:List.of("jpeg","tiff")) {
            var a=image(name,'A');
            assertEquals(4,a.pixelWidth());
            assertEquals(6,a.pixelHeight());
            assertEquals(-6,a.y(),.001);
            for (int shift:List.of(0,8,16,24))
                assertEquals((0xff326496>>>shift)&255,(pixel(a,.5,.5)>>>shift)&255,name.equals("jpeg")?2:0);
            var b=image(name,'B');
            assertArrayEquals(a.argb(),b.argb());
            assertEquals(1.2,b.x(),.001);
            assertEquals(-7.2,b.y(),.001);
        }
        assertArrayEquals(new int[]{0x80ff8000,0xff0000ff},image("raw",'A').argb());
    }

    @Test void svgPaletteStylesMaskAndEmbeddedImage() throws IOException {
        assertEquals(0xffff0000,pixel(image("styled",'A'),.5,.5));
        assertEquals(0xffff8000,pixel(image("styled",'B'),.5,.5));
        var library=FontLibrary.load(List.of(Path.of("target/styled.ttf")),DocumentLimits.DEFAULT);
        var font=new UnicodeFace(List.of(library.single()),12,90,DocumentLimits.DEFAULT.newBudget(),
                new OpenTypeLanguage(0,0,true,Map.of(),Map.of(),1));
        var green=assertInstanceOf(PageModel.Image.class,font.resolve('A',null).mask());
        assertEquals(0xff00ff00,pixel(green,.5,.5));
        assertEquals(90,green.vector().rotation());
    }

    @Test void rejectExternalSvgAndExcessiveRasters() {
        for (String svg:List.of("<svg><script/></svg>","<svg><use href='https://invalid.example/x'/></svg>",
                "<svg><style>@import 'a.css'</style></svg>","<svg><image href='data:image/svg+xml;base64,AAAA'/></svg>",
                "<svg><style>g{mask:url(https://example.org)}</style></svg>","<svg><foreignObject/></svg>",
                "<!DOCTYPE svg><svg/>","<svg><rect fill='url(file:///x)'/></svg>"))
            assertThrows(IOException.class,()->GlyphInput.validate(svg.getBytes(StandardCharsets.UTF_8)));
        assertThrows(IOException.class,()->GlyphInput.checkSize(50000,50000,DocumentLimits.DEFAULT.newBudget()));
    }

    @Test void reserveBeforeDecodingEachColorSource() throws IOException {
        Assumptions.assumeTrue(Boolean.getBoolean("afp.test.harfBuzz"));
        for (String name:List.of("svg","gradients","bitmap")) {
            var font=face(name,0,new DocumentLimits(10,64000000));
            assertThrows(IOException.class,()->font.resolve('A',null));
        }
    }
}
