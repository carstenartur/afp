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

class AfpImagePlacementTest {
    private static void field(OutputStream out,int id,byte[] body) throws IOException {
        new StructuredField(id,0,0,body).write(out);
    }
    private static void image(OutputStream out,boolean positioned) throws IOException {
        field(out,0xd3a8fb,new byte[0]);
        if(positioned) {
            field(out,0xd3a8c7,new byte[0]);
            field(out,0xd3a6c3,new byte[]{8,0x4b,0,0,2,(byte)208,2,(byte)208,9,0x4c,2,0,0,80,0,0,40});
            byte[] position=new byte[24];
            position[0]=1; position[1]=23; position[4]=10; position[7]=20;
            field(out,0xd3acc3,position);
            field(out,0xd3a9c7,new byte[0]);
        }
        field(out,0xd3eefb,new byte[]{(byte)0x91,0,(byte)0x94,9,0,2,(byte)208,2,(byte)208,0,8,0,2,
                (byte)0x95,2,3,1,(byte)0xfe,(byte)0x92,0,2,(byte)0x80,1,(byte)0x93,0});
        field(out,0xd3a9fb,new byte[0]);
    }
    @Test void placementDoesNotLeakIntoNextImage() throws IOException {
        var input=new ByteArrayInputStream(AfpFixtures.textPage(List.of(new AfpFixtures.Line(100,200,new byte[]{(byte)0xc1}))));
        var out=new ByteArrayOutputStream();
        StructuredField f;
        while((f=StructuredField.read(input))!=null) {
            if(f.identifier()==0xd3a9af) { image(out,true); image(out,false); }
            f.write(out);
        }
        var pages=new ArrayList<PageModel>();
        new AfpPageReader(new FontResource("Serif",Charset.forName("IBM037"),12,Map.of()))
                .read(new ByteArrayInputStream(out.toByteArray()),pages::add);
        var first=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(1));
        var second=assertInstanceOf(PageModel.Image.class,pages.getFirst().marks().get(2));
        assertEquals(10.0,first.x()); assertEquals(20.0,first.y());
        assertEquals(80.0,first.width()); assertEquals(40.0,first.height());
        assertEquals(0.0,second.x()); assertEquals(0.0,second.y());
        assertEquals(8.0,second.width()); assertEquals(2.0,second.height());
        assertArrayEquals(first.argb(),second.argb());
    }
}
