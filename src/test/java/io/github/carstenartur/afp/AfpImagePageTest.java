package io.github.carstenartur.afp;

import java.io.*;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpImagePageTest {
    @Test void readsTextAndImageOnSamePage() throws IOException {
        var input=new ByteArrayInputStream(AfpFixtures.textPage(List.of(new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        var out=new ByteArrayOutputStream();
        StructuredField field;
        while((field=StructuredField.read(input))!=null) {
            if(field.identifier()==0xd3a9af) {
                new StructuredField(0xd3a8fb,0,0,new byte[0]).write(out);
                new StructuredField(0xd3eefb,0,0,new byte[]{0x70,0,(byte)0x91,1,(byte)0xff,(byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                        (byte)0x95,2,3,1,(byte)0xfe,(byte)0x92,0,2,(byte)0x80,1,(byte)0x93,0,0x71,0}).write(out);
                new StructuredField(0xd3a9fb,0,0,new byte[0]).write(out);
            }
            field.write(out);
        }
        var pages=new ArrayList<PageModel>();
        new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(out.toByteArray()),pages::add);
        assertEquals(2,pages.getFirst().marks().size());
        assertInstanceOf(PageModel.Text.class,pages.getFirst().marks().get(0));
        var image=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(1));
        assertEquals(0xff000000,image.argb()[15]);
    }
}
