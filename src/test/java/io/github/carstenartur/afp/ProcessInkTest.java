// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.DocumentLimits;
import io.github.carstenartur.afp.render.DocumentPage;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.document.Page;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ProcessInkTest {
    private static final String CMYK = "00040000000008080808";

    static final class Capture implements Page.Canvas {
        final List<Integer> fills = new ArrayList<>(), strokes = new ArrayList<>(), text = new ArrayList<>();
        Page.Gradient gradient;
        public void save() {}
        public void restore() {}
        public void transform(double a,double b,double c,double d,double e,double f) {}
        public void clip(Page.Shape shape,boolean evenOdd) {}
        public void path(Page.Shape shape,boolean evenOdd,Integer fill,Integer ink,Page.Stroke stroke) {
            path(shape,evenOdd,fill,ink,stroke,null,null);
        }
        public void path(Page.Shape shape,boolean evenOdd,Integer fill,Integer ink,Page.Stroke stroke,
                         Integer fillCmyk,Integer strokeCmyk) {
            if (fill!=null) fills.add(fillCmyk);
            if (ink!=null) strokes.add(strokeCmyk);
        }
        public void text(String family,String value,double size,double x,double y,int argb) { text.add(null); }
        public void text(String family,String value,double size,double x,double y,int argb,Integer cmyk) {
            text.add(cmyk);
        }
        public void shade(Page.Gradient value) { gradient=value; }
        public void jpeg(Object key,int w,int h,Supplier<byte[]> data) { fail("Unexpected JPEG"); }
        public void pixels(int w,int h,int[] argb) { fail("Unexpected image"); }
    }

    static Capture replay(List<PageModel.Mark> marks) throws IOException {
        var ink = new Capture();
        new DocumentPage(new PageModel(200, 200, marks)).replay(ink);
        return ink;
    }

    @Test void ptocaRulesAndTextCarryExplicitInksAndResetOnStc() throws IOException {
        var reader = new PtocaTextInterpreter(StandardCharsets.US_ASCII, "mono", 10, 1, 1);
        String chain = "2bd304c7000104d300021081"+CMYK+"00ffffff"
                +"07e5000300010007e7000300010003db410475000004c7000603da42";
        PtocaReader.read(HexFormat.of().parseHex(chain),reader);
        var capture = replay(reader.resolvedMarks());
        assertEquals(List.of(0x00ffffff,0x00ffffff),capture.strokes);
        assertEquals(0x00ffffff,capture.text.getFirst());
        assertNull(capture.text.getLast());
        assertEquals("B",reader.marks().getLast().value());
        assertEquals(reader.marks().getFirst().argb(),reader.marks().getLast().argb());
    }

    @Test void identicalBlackPreviewsDoNotLoseDistinctTextOutlineInks() throws IOException {
        var reader = new PtocaTextInterpreter(StandardCharsets.US_ASCII, "mono", 10, 1, 1);
        var outline = new PageModel.Path(List.of(new PageModel.Move(0,0),new PageModel.To(1,1)),0xff000000,null,1);
        FocaFace font = (code,spacing) -> new FocaFace.Glyph(outline,1);
        reader.nativeFonts(Map.of(1,font),DocumentLimits.DEFAULT.newBudget());
        String chain = "2bd304c7000104d3000203f1011081"+CMYK+"000000ff03db41"
                +"1081"+CMYK+"ffffffff03da41";
        PtocaReader.read(HexFormat.of().parseHex(chain),reader);
        assertEquals(List.of(0x000000ff,0xffffffff),replay(reader.resolvedMarks()).fills);
        assertNull(outline.fillCmyk());
    }

    @Test void mixedGlyphLayersDistinguishPaletteBlackFromForegroundInk() throws IOException {
        var reader = new PtocaTextInterpreter(StandardCharsets.US_ASCII, "mono", 10, 1, 1);
        var bitmap = new PageModel.Image(0,0,1,1,1,1,new int[]{0xff000000});
        var black = new PageModel.Path(List.of(new PageModel.Move(0,0),new PageModel.To(1,1)),0xff000000,null,1);
        FocaFace font = (code,spacing) -> new FocaFace.Glyph(black,1,List.of(bitmap,black),java.util.Set.of(0,1));
        reader.nativeFonts(Map.of(1,font),DocumentLimits.DEFAULT.newBudget());
        PtocaReader.read(HexFormat.of().parseHex("2bd304c7000104d3000203f1011081"+CMYK+"ff00000003da41"),reader);
        var marks=reader.resolvedMarks();
        assertSame(black,((PageModel.Positioned)marks.get(0)).mark());
        assertSame(bitmap,((PageModel.Positioned)marks.get(1)).mark());
        var foreground=(PageModel.Path)((PageModel.Positioned)marks.get(2)).mark();
        assertEquals(0xff000000,foreground.fillCmyk());
        assertEquals(0xff00ffff,foreground.fillArgb());
    }

    @Test void legacyCallbackStillReceivesRgbPreview() throws IOException {
        var colors = new ArrayList<Integer>();
        var listener = new PtocaReader.Listener() {
            @Override public void textColor(int argb) { colors.add(argb); }
        };
        PtocaReader.read(HexFormat.of().parseHex("2bd31081"+CMYK+"ff00000004740000"),listener);
        assertEquals(List.of(0xff00ffff,0xff000000),colors);
    }

    @Test void standardOcaColorsIncludeDefaultMediumAndRetiredPrecision() throws IOException {
        var colors = new ArrayList<Integer>();
        var listener = new PtocaReader.Listener() {
            @Override public void textColor(int argb) { colors.add(argb); }
        };
        PtocaReader.read(HexFormat.of().parseHex("2bd30475ff070575ff02000475ff08047500010474ffff"),listener);
        assertEquals(List.of(0xff000000,0xffff0000,0xffffffff,0xff0000ff,0xff000000),colors);
        assertThrows(IOException.class, () -> PtocaReader.read(HexFormat.of().parseHex("2bd30474ff09"),listener));
        assertThrows(IOException.class, () -> PtocaReader.read(HexFormat.of().parseHex("2bd3037400"),listener));
    }
}
