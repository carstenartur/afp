package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.*;
import io.github.carstenartur.afp.render.PageModel.*;
import java.io.IOException;
import java.util.*;
import org.junit.jupiter.api.Test;

class GocaTest {
    private static final String POSITION="01170000640000c800002d000000000000000000002d0001";
    private static final PageGeometry PAGE=new PageGeometry(612,792,.3,.3);
    private static final String LINE="810400640064";

    private static String segment(int flags,String data) {
        return "700c0000000000%02x%04x00000000".formatted(flags,data.length()/2)+data;
    }

    private static StructuredField field(int tag,String hex) {
        return new StructuredField(tag,0,0,HexFormat.of().parseHex(hex));
    }

    private static List<Mark> render(String defaults,String segments) throws IOException {
        var reader=new GocaReader(new DocumentBudget(1000,65536),0,PAGE);
        reader.field(field(0xd3a66b,"034301084b000009600960094c02000064000064"));
        reader.field(field(0xd3ac6b,POSITION));
        reader.field(field(0xd3a6bb,defaults+"f612400000000960096000000000006400000064"));
        reader.field(field(0xd3eebb,segments));
        var result=new ArrayList<Mark>();
        reader.finish(result,(id,b,i,n)->new GocaText.Run(new String(b,i,n,java.nio.charset.StandardCharsets.US_ASCII),"monospace",10,6));
        return result;
    }

    private static Mark mark(List<Mark> marks,int i) {
        return ((Positioned)marks.get(i)).mark();
    }

    @Test void mappingUsesPageUnitsForPlacementAndLocalUnitsForContent() throws IOException {
        var area=new ObjectAreaDescriptor(720,720,120,60);
        var pos=HexFormat.of().parseHex(POSITION);
        pos[15]=5;
        pos[18]=7;
        for (int[] row : new int[][]{{16,35,67,1,1},{32,60,60,2,2},{48,75,75,1,1},{96,30,60,4,2}}) {
            var state=GocaMapping.resolve(PAGE,area,pos,row[0],30,30).state();
            assertEquals(new Transform(row[3],0,0,row[4],row[1],row[2]),state.transform());
            assertEquals(30,state.clips().getFirst().transform().e());
        }
        pos[8]=45; pos[10]=90;
        var rotated=GocaMapping.resolve(PAGE,area,pos,96,30,30).state();
        assertEquals(new Transform.Point(-30,180),rotated.transform().apply(30,30));
        assertEquals(new Transform.Point(-30,180),rotated.clips().getFirst().transform().apply(120,60));
        pos[9]=60; pos[11]=60;
        var t=GocaMapping.resolve(PAGE,area,pos,32,30,30).state().transform();
        assertEquals(2*Math.cos(Math.toRadians(90.5)),t.a(),1e-10);
        pos[11]=58;
        assertThrows(IOException.class,()->GocaMapping.resolve(PAGE,area,pos,32,30,30));
    }

    @Test void splitInsideOrderRetainsPrologAndNewSegmentsResetDefaults() throws IOException {
        var defaults="21060080008f000a210801f0008f02030103";
        var marks=render(defaults,segment(16,"0401000a023e00810400")+segment(6,"640064")
                +segment(128,"ff")+segment(0,"190119000a010a00"+LINE));
        assertEquals(2,marks.size());
        assertEquals(0xffff0000,((Path)mark(marks,0)).strokeArgb());
        var path=(Path)mark(marks,1);
        assertEquals(0xffff8000,path.strokeArgb());
        assertEquals(.9,path.strokeWidth(),1e-8);
        assertEquals(Cap.BUTT,path.stroke().cap());
        assertEquals(Join.MITER,path.stroke().join());
        assertEquals(2.7,path.stroke().dash().getFirst(),1e-8);
    }

    @Test void imagesUsePaddedRowsAndTransparentBackground() throws IOException {
        var image=(Image)mark(render("",segment(0,"0a01d10a0001006400000009000292028080")
                +segment(6,"000101ab9202407f9300")),0);
        assertEquals(2.7,image.width(),1e-8);
        assertEquals(0xff0000ff,image.argb()[8]);
        assertEquals(0xff0000ff,image.argb()[10]);
        assertEquals(2,Arrays.stream(image.argb()).skip(1).filter(v->v!=0).count());
    }

    @Test void roundBoxesAndMarkers() throws IOException {
        var marks=render("",segment(0,"08000c020d0528106880c00e20000000000000640064001400286000"
                +"2602000a3704000a00142907c208001000100020002029408200"+LINE));
        var box=(Path)mark(marks,0);
        assertEquals(4,box.segments().stream().filter(Cubic.class::isInstance).count());
        assertEquals(new Move(3,30),box.segments().getFirst());
        assertEquals(0xffff8000,((Path)mark(marks,1)).fillArgb());
        assertEquals(new Move(9.6,20.4),((Path)mark(marks,3)).segments().getFirst());
        for (int i=0;i<=10;i++)
            assertEquals(1,render("",segment(0,"29%02x8200".formatted(i))).size());
    }

    @Test void rejectMalformedOrdersBeforeAllocation() {
        for (String data : List.of("91060000ffffffff","91060000000900019201809300","9300",
                "3706000000000001","c200","2602ff10","c00c20000000000000640064ffff","3e00"))
            assertThrows(IOException.class,()->render("",segment(0,data)),data);
        assertThrows(IOException.class,()->render("",segment(6,LINE)));
        assertThrows(IOException.class,()->render("",segment(16,LINE)));
        assertThrows(IOException.class,()->render("210501f0008f01",segment(0,LINE)));
    }
    @Test void characterCellRotationAndCurrentPosition() throws IOException {
        var marks=render("",segment(0,"380039023a01330400140028340400000001350400000000"
                +"c306000a00144142830143"+LINE));
        assertEquals(4,marks.size());
        assertEquals("B",((Text)mark(marks,1)).value());
        var pos=((Positioned)marks.get(1)).state().transform();
        assertEquals(new Transform.Point(33,78),pos.apply(6,0));
        assertEquals(new Move(3,24),((Path)mark(marks,3)).segments().getFirst());
    }

    @Test void patternsAreLocalAndBilevelTilesTakeCurrentColor() throws IOException {
        String area="6880c00a200000000000006400646000";
        String tile="de0d00000001010000000800000001d10a000000010000000800019201aa93005e00";
        String use="080128010a02a0060000000a0014"+area;
        var marks=render("",segment(0,tile+use+"df0400000101"));
        var image=(Image)((Path)mark(marks,0)).fillStyle();
        assertEquals(3,image.x());
        assertEquals(24,image.y());
        assertEquals(0xffff0000,image.argb()[0]);
        assertEquals(0,image.argb()[1]);
        assertThrows(IOException.class,()->render("",segment(0,tile)+segment(0,use)));
        assertThrows(IOException.class,()->render("",segment(0,tile+"df03000001"+use)));
        for (int i=1;i<=14;i++) {
            var hatch=(Path)mark(render("",segment(0,"28%02x".formatted(i)+area)),0);
            long count=Arrays.stream(((Image)hatch.fillStyle()).argb()).filter(v->v!=0).count();
            assertTrue(count>0 && count<64);
        }
        assertTrue(render("",segment(0,"280f"+area)).isEmpty());
    }

    @Test void gradientGeometryAndStopColorsReachRaster() throws IOException {
        String colors="0d00010000000008080800ff00000000ff0101138800ff00";
        String area="080128016880c00a200000000000006400646000";
        String linear="fedc0024000001010000000000640000"+colors;
        String radial="22080032001900000000fedd002800000101003200320000003200320100"+colors;
        for (String gradient : List.of(linear,radial)) {
            var marks=render("",segment(0,gradient+area));
            var fill=(Gradient)((Path)mark(marks,0)).fillStyle();
            assertEquals(gradient.equals(radial),fill.radial());
            assertEquals(0xff00ff00,fill.stops().get(1).argb());
            var raster=new java.awt.image.BufferedImage(100,100,java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var graphics=raster.createGraphics();
            try {
                new io.github.carstenartur.afp.render.Java2DRenderer(graphics).render(
                        new io.github.carstenartur.afp.render.PageModel(100,100,marks));
            } finally { graphics.dispose(); }
            int center=raster.getRGB(45,75);
            assertTrue(fill.radial() ? (center>>16&255)>250 : (center>>8&255)>250);
        }
        assertThrows(IOException.class,()->render("",segment(0,linear.replace("1388","2711")+area)));
    }

    private static final String CMYK="00040000000008080808";

    @Test void cmykBilevelMasksKeepCoverageAndTakeTheCurrentInk() throws IOException {
        String mask="d10a000000010000000800019201aa9300";
        String tile="de0d00000001010000000800000001"+mask+"5e00";
        String ink="b20e"+CMYK+"ff000000";
        String area="6880c00a200000000000006400646000";
        var image=(Image)mark(render("",segment(0,ink+mask)),0);
        var custom=(Path)mark(render("",segment(0,tile+ink+"08012801"+area)),0);
        var hatch=(Path)mark(render("",segment(0,ink+"2809"+area)),0);
        for (var raster:List.of(image,(Image)custom.fillStyle(),(Image)hatch.fillStyle())) {
            assertEquals(0xff000000,raster.ink(0));
            assertEquals(0xff00ffff,raster.pixel(0));
            assertEquals(255,raster.alpha(0));
            assertEquals(0,raster.alpha(1));
        }
    }

    @Test void originalInkIsIndependentOfTheRgbPreviewAndResetsBetweenOrders() throws IOException {
        String defaultInk="21121020008f"+CMYK+"000000ff";
        String explicitInk="b20e"+CMYK+"fecc99ff";
        String box="68c0c00a200000000000006400646000";
        var marks=render(defaultInk,segment(0,LINE+explicitInk+box+"830141290782000a02"
                +LINE+"26020000"+LINE)+segment(0,LINE));
        var stroke=assertInstanceOf(Path.class,mark(marks,0));
        var both=assertInstanceOf(Path.class,mark(marks,1));
        var replay=ProcessInkTest.replay(marks);
        assertEquals(List.of(0xfecc99ff,0xfecc99ff),replay.fills);
        assertEquals(List.of(0xfecc99ff),replay.text);
        assertEquals(Arrays.asList(0xff,0xfecc99ff,null,0xff,0xff),replay.strokes);
        assertEquals(0x000000ff,stroke.strokeCmyk());
        assertEquals(stroke.strokeArgb(),both.fillArgb());
        assertEquals(0xfecc99ff,both.fillCmyk());
        assertEquals(both.fillCmyk(),both.strokeCmyk());
        assertEquals(both.fillCmyk(),assertInstanceOf(Text.class,mark(marks,2)).cmyk());
        assertEquals(both.fillCmyk(),assertInstanceOf(Path.class,mark(marks,3)).fillCmyk());
        assertNull(assertInstanceOf(Path.class,mark(marks,4)).strokeCmyk());
        for (int i=5;i<7;i++) assertEquals(0x000000ff,((Path)mark(marks,i)).strokeCmyk());
    }

    @Test void cmykGradientsKeepFourChannelsAtEveryStop() throws IOException {
        String colors="0e"+CMYK+"ff000000000000ff0101138800ff0000";
        String area="080128016880c00a200000000000006400646000";
        String linear="fedc0027000001010000000000640000"+colors;
        String radial="22080032001900000000fedd002b00000101003200320000003200320100"+colors;
        for (String gradient : List.of(linear,radial)) {
            var marks=render("",segment(0,gradient+area));
            var fill=assertInstanceOf(Gradient.class,((Path)mark(marks,0)).fillStyle());
            assertEquals(gradient.equals(radial),fill.radial());
            assertEquals(List.of(0xff000000,0x00ff0000,0x000000ff),fill.stops().stream().map(Stop::cmyk).toList());
            assertEquals(List.of(0xff00ffff,0xffff00ff,0xff000000),fill.stops().stream().map(Stop::argb).toList());
            var replay=ProcessInkTest.replay(marks);
            assertEquals(fill.stops().stream().map(Stop::cmyk).toList(),
                    replay.gradient.stops().stream().map(io.github.carstenartur.document.Page.Stop::cmyk).toList());
        }
        for (String broken : List.of(linear.replace("0027","0026"),linear.replace("0e0004","0d0004"),
                linear.replace("08080808","08080800"),linear.replace("1388","2711")))
            assertThrows(IOException.class,()->render("",segment(0,broken+area)));
    }

    @Test void descriptorTextAndProcessDefaultsAndLab() throws IOException {
        var marks=render("21080280008f00000001"+"21111020008f00010000000008080800123456",
                segment(0,"830141"+LINE));
        assertEquals(0xff123456,((Text)mark(marks,0)).argb());
        assertEquals(-1,((Positioned)marks.getFirst()).state().transform().b());
        var lab="b20d00080000000008080800";
        var paths=render("",segment(0,lab+"ff0000"+LINE+lab+"000000"+LINE));
        assertEquals(0xffffffff,((Path)mark(paths,0)).strokeArgb());
        assertEquals(0xff000000,((Path)mark(paths,1)).strokeArgb());
    }
}
