package io.github.carstenartur.afp.render;

import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.document.pdf.PdfDocument;
import io.github.carstenartur.document.raster.RasterPage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SharedPaintTest {
    private static DocumentPage page(boolean radial,PageModel.Spread spread) {
        var gradient=new PageModel.Gradient(radial,new Transform(100,0,0,100,10,10),spread,
                List.of(new PageModel.Stop(0,0xffff0000),new PageModel.Stop(.5,0xff00ff00),
                        new PageModel.Stop(1,0xff0000ff)));
        var path=new PageModel.Path(List.of(new PageModel.Move(10,10),new PageModel.To(110,10),
                new PageModel.To(110,110),new PageModel.To(10,110),new PageModel.Close()),
                0xff000000,null,1,false,PageModel.Stroke.DEFAULT,gradient);
        return new DocumentPage(new PageModel(120,120,List.of(path)));
    }

    @Test void gradientReplayClipsAndPreservesThreeStops() throws IOException {
        for(boolean radial:new boolean[]{false,true}){
            var page=page(radial,PageModel.Spread.PAD);
            int[] rgb=RasterPage.render(page,120,120);
            assertEquals(0xffffffff,rgb[9*120+10]);
            assertEquals(0xffffffff,rgb[10*120+110]);
            assertTrue((rgb[10*120+10]>>16&255)>248);
            assertTrue((rgb[10*120+60]>>8&255)>248);
            assertTrue((rgb[10*120+109]&255)>248);
            var out=new ByteArrayOutputStream();
            var doc=new PdfDocument(out,null);
            doc.accept(page);
            doc.finish();
            String pdf=out.toString(StandardCharsets.US_ASCII);
            assertTrue(pdf.contains("/ShadingType "+(radial?3:2)));
            assertTrue(pdf.contains("/FunctionType 3"));
            assertTrue(pdf.contains("/Bounds [0.5 "));
            assertTrue(pdf.contains("W n"));
        }
    }

    @Test void repeatingGradientsAreNeverSilentlyClamped() {
        var page=page(false,PageModel.Spread.REPEAT);
        assertThrows(IOException.class,()->RasterPage.render(page,120,120));
    }

    @Test void curvedSharedFillMatchesDesktopWithClippingAndFractionalEdges() throws IOException {
        var shape=new PageModel.Path(List.of(new PageModel.Move(.25,1),new PageModel.Cubic(0,15,12,16,15,2),
                new PageModel.Close()),0xff773311,null,1);
        var page=new PageModel(16,16,List.of(shape));
        var target=new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g=target.createGraphics();
        try { g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,16,16); } finally { g.dispose(); }
        Java2DRenderer.renderRgb(page,target,1);
        assertArrayEquals(target.getRGB(0,0,16,16,null,0,16),RasterPage.render(new DocumentPage(page),16,16));
        assertThrows(IllegalArgumentException.class,()->RasterPage.render(new DocumentPage(page),3000,3000));
    }
}
