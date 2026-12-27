package io.github.carstenartur.afp.render;

import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SharedPolygonsTest {
    @Test void topDownAndPartialCoverageOnRgb() {
        var path = new PageModel.Path(List.of(new PageModel.Move(1.25,1),new PageModel.To(4,1),
                new PageModel.To(4,3),new PageModel.To(1.25,3),new PageModel.Close()),0xffff0000,null,1);
        var page = new PageModel(6,8,List.of(path));
        var target = new BufferedImage(12,16,BufferedImage.TYPE_INT_RGB);
        Java2DRenderer.renderRgb(page,target,2);
        assertEquals(0xffff0000,target.getRGB(3,3));
        assertEquals(0xff800000,target.getRGB(2,3));
        assertEquals(0xff000000,target.getRGB(3,12));
        assertThrows(IllegalArgumentException.class,()->Java2DRenderer.renderRgb(page,target,0));
    }
}
