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
        assertEquals(4.8,linear.width(),0.001);
        assertEquals(-8.4,linear.y(),0.001);
        assertTrue((pixel(linear,.05,.5)&255)<30);
        assertTrue((pixel(linear,.95,.5)&255)>220);
        var radial=image("gradients",'B');
        assertTrue((pixel(radial,.5,.5)&255)<30);
        assertTrue((pixel(radial,.5,.05)&255)>220);
        var sweep=image("paint",'A');
        assertEquals(64,pixel(sweep,.5,.1)&255,10);
        assertEquals(191,pixel(sweep,.5,.9)&255,10);
    }

    @Test void multiplyOnlyInsideSourceClip() throws IOException {
        var paint=image("paint",'B');
        var linear=image("gradients",'A');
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
        assertEquals(2,out.toString().split("data:image/png;base64,").length-1);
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

    @Test void rejectExternalSvgAndExcessiveRasters() {
        for (String svg:List.of("<svg><script/></svg>","<svg><use href='https://invalid.example/x'/></svg>",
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
