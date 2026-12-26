package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.Java2DRenderer;
import io.github.carstenartur.afp.render.PageModel;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class XafpResourceTest {
    @Test void wideRulesStopAtTheirEndpoints() {
        var pixels=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        var graphics=pixels.createGraphics();
        try {
            new Java2DRenderer(graphics).render(new PageModel(32,32,
                    List.of(new PageModel.Line(10,16,22,16,14,0xff123456))));
        } finally { graphics.dispose(); }
        assertEquals(0,pixels.getRGB(9,16));
        assertEquals(0xff123456,pixels.getRGB(10,16));
        assertEquals(0xff123456,pixels.getRGB(21,16));
        assertEquals(0,pixels.getRGB(22,16));
    }

    @Test void mappedHeightInTwentiethsOfAPoint() throws IOException {
        var group=HexFormat.of().parseHex("00320c028500e3f1f0f0f1f2f5f20c028600c3e9c1c4f8c4404004240501"
                +"141f050501180000050000000000000000000060");
        var ref=CodedFontMapping.parse(group,null).get(1);
        assertEquals(280,assertInstanceOf(CodedFontMapping.CharacterSetReference.class,ref).height());
        group[36]=1;
        assertThrows(IOException.class,()->CodedFontMapping.parse(group,null));
    }

    @Test void extendedColorAndReset() throws IOException {
        var colors=new ArrayList<Integer>();
        PtocaReader.read(HexFormat.of().parseHex("2bd31081000100000000080808001234560004740000"),
                new PtocaReader.Listener() {
                    @Override public void textColor(int argb) { colors.add(argb); }
                });
        assertEquals(List.of(0xff123456,0xff000000),colors);
    }

    @Test void outlineLimitIsCumulativeAndOptIn() throws IOException {
        var budget=new DocumentLimits(100,100,3).newBudget();
        budget.reserveOutlineSegments(2);
        budget.reserveOutlineSegments(1);
        assertThrows(IOException.class,()->budget.reserveOutlineSegments(1));
        assertThrows(IOException.class,()->DocumentLimits.DEFAULT.newBudget().reserveOutlineSegments(1_000_001));
    }

    @Test void namedImageSegmentAllowsAtMostFourBytes() throws IOException {
        new IocaImageReader(64,true).parameter(0x70,new byte[4]);
        assertThrows(IOException.class,()->new IocaImageReader(64,true).parameter(0x70,new byte[5]));
    }

    private JpegResources container(byte[] bytes,int limit) throws IOException {
        var photos=new JpegResources(new DocumentLimits(limit,65536).newBudget());
        String type="181000010000dc0006072b12000401011700000000000000";
        String name="c7d9f0f0f0f0f0f1";
        var hex=HexFormat.of();
        assertTrue(photos.accept(new StructuredField(0xd3a8ce,0,0,
                hex.parseHex(name+"00000a219200000000000000"+type)),"GR000001"));
        photos.accept(new StructuredField(0xd3a892,0,0,hex.parseHex(name+type)),null);
        photos.accept(new StructuredField(0xd3ee92,0,0,bytes),null);
        photos.accept(new StructuredField(0xd3a992,0,0,hex.parseHex(name)),null);
        photos.accept(new StructuredField(0xd3a9ce,0,0,hex.parseHex(name)),"GR000001");
        return photos;
    }

    @Test void jpegPlacementSharesBoundedDataAndRejectsBadFrames() throws IOException {
        var out=new java.io.ByteArrayOutputStream();
        assertTrue(javax.imageio.ImageIO.write(new BufferedImage(4,2,BufferedImage.TYPE_INT_RGB),"jpeg",out));
        var photos=container(out.toByteArray(),8);
        var include=new ImageInclude("GR000001",new io.github.carstenartur.afp.model.ObjectArea(5,6,40,30),false,true);
        var budget=DocumentLimits.DEFAULT.newBudget();
        var mark=photos.place(include,budget);
        assertSame(mark.mark(),photos.place(include,budget).mark());
        assertEquals(10,mark.state().transform().a());
        assertEquals(15,mark.state().transform().d());
        assertThrows(IOException.class,()->container(out.toByteArray(),7));
        assertThrows(IOException.class,()->container(java.util.Arrays.copyOf(out.toByteArray(),out.size()-2),8));
        assertThrows(IOException.class,()->photos.place(include,new DocumentLimits(8,1).newBudget()));
    }
}
