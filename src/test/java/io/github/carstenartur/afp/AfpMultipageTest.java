package io.github.carstenartur.afp;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpMultipageTest {
    @Test void preservesPageOrderAndIndependentGeometry() throws IOException {
        var line = new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1});
        var bytes = AfpFixtures.document(List.of(
                new AfpFixtures.Page(3000,3000,2550,3300,List.of(line)),
                new AfpFixtures.Page(6000,3000,3000,1500,List.of(line))));
        var pages = new ArrayList<PageModel>();
        new AfpPageReader(new FontResource("Monospaced",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(bytes),pages::add);
        assertEquals(2,pages.size());
        assertEquals(612.0,pages.get(0).width(),1e-9);
        assertEquals(792.0,pages.get(0).height(),1e-9);
        assertEquals(360.0,pages.get(1).width(),1e-9);
        assertEquals(360.0,pages.get(1).height(),1e-9);
        var first = assertInstanceOf(PageModel.Text.class,pages.get(0).marks().getFirst());
        var second = assertInstanceOf(PageModel.Text.class,pages.get(1).marks().getFirst());
        assertEquals(24.0,first.x(),1e-9);
        assertEquals(12.0,second.x(),1e-9);
        assertEquals(48.0,second.y(),1e-9);
    }
}
