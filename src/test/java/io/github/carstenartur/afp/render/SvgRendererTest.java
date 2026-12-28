package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SvgRendererTest {
    @Test void writesParseableSvgAndEscapesText() throws Exception {
        var output = new StringWriter();
        var renderer = new SvgRenderer(output);
        var page = new PageModel(100, 200, List.of(
                new PageModel.Text(10, 20, "<A & B>", "Serif", 12, 0xff112233),
                new PageModel.Line(1, 2, 3, 4, 1, 0x80123456)));
        renderer.render(page);
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        var document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(output.toString())));
        assertEquals("http://www.w3.org/2000/svg", document.getDocumentElement().getNamespaceURI());
        assertEquals("<A & B>", document.getElementsByTagNameNS("*", "text").item(0).getTextContent());
        assertEquals(1, document.getElementsByTagNameNS("*", "line").getLength());
        assertThrows(IOException.class, () -> renderer.render(page));
    }
    @Test void preservesRgbFormattingAndSupplementaryCharacters() throws Exception {
        var output = new StringWriter();
        String value = "A" + Character.toString(0x1f600);
        new SvgRenderer(output).render(new PageModel(100, 200, List.of(
                new PageModel.Text(10, 20, value, "Serif", 12, 0x80000001),
                new PageModel.Line(1, 2, 3, 4, 1, 0xffabcdef))));
        assertTrue(output.toString().contains("fill=\"#000001\""));
        assertTrue(output.toString().contains("stroke=\"#abcdef\""));
        var document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new InputSource(new StringReader(output.toString())));
        assertEquals(value, document.getElementsByTagName("text").item(0).getTextContent());
    }

    @Test void rejectsInvalidXmlCodePoints() {
        for (String value : List.of("\u0000", "\ud800", "\udc00", "\uffff")) {
            var page = new PageModel(100, 200, List.of(
                    new PageModel.Text(10, 20, value, "Serif", 12, 0xff000000)));
            assertThrows(IOException.class, () -> new SvgRenderer(new StringWriter()).render(page));
        }
    }

    @Test void workerSlotsStayStableAndOverflowIsSelfContained() throws Exception {
        var sent=new java.util.ArrayList<byte[]>();
        var cache=new SvgWriter.JpegCache(sent::add);
        var marks=new java.util.ArrayList<PageModel.Mark>();
        for (int i=0;i<257;i++) marks.add(new PageModel.Jpeg(1,1,new byte[]{(byte)i}));
        var first=new StringWriter();
        new SvgWriter(first,RasterImages::png,p->"",cache).render(new PageModel(10,10,marks));
        assertEquals(256,sent.size());
        assertTrue(first.toString().contains("data-afp-photo='255'"));
        assertTrue(first.toString().contains("href='data:image/jpeg;base64,AA=='"));
        var next=new StringWriter();
        new SvgWriter(next,RasterImages::png,p->"",cache).render(new PageModel(10,10,List.of(marks.getFirst())));
        assertTrue(next.toString().contains("data-afp-photo='0'"));
        assertEquals(256,sent.size());
        var standalone=new StringWriter();
        new SvgRenderer(standalone).render(new PageModel(10,10,List.of(marks.getFirst())));
        assertFalse(standalone.toString().contains("data-afp-photo"));
        assertTrue(standalone.toString().contains("href='data:image/jpeg;base64,AA=='"));
    }

    @Test void cacheRefusalRetainsTheImageAndReleasesSlots()throws Exception {
        var memory=new io.github.carstenartur.document.MemoryBudget(1);
        var sent=new java.util.ArrayList<byte[]>();
        try(var photos=new SvgWriter.JpegCache(memory,sent::add);
            var outlines=new SvgWriter.OutlineCache(memory)){
            var output=new StringWriter();
            new SvgWriter(output,RasterImages::png,p->"",photos,outlines).render(new PageModel(10,10,
                    List.of(new PageModel.Jpeg(1,1,new byte[]{1}),new PageModel.Jpeg(1,1,new byte[]{2}))));
            assertEquals(1,sent.size());
            assertEquals(1,memory.used());
            assertTrue(output.toString().contains("href='data:image/jpeg;base64,Ag=='"));
        }
        assertEquals(0,memory.used());
    }

    @Test void writesLargeImageDataInBoundedBlocksWithStandardPadding() throws IOException {
        var image=new PageModel.Image(0,0,1,1,1,1,new int[]{-1});
        for (int length:new int[]{12287,12288,12289,12290,24576,29000}) {
            var bytes=new byte[length];
            new java.util.Random(27).nextBytes(bytes);
            var text=new StringWriter(){
                @Override public void write(char[] data,int offset,int size) {
                    assertTrue(size<=16384);
                    super.write(data,offset,size);
                }
                @Override public void write(String value) {
                    assertTrue(value.length()<=16384);
                    super.write(value);
                }
            };
            new SvgWriter(text,ignored->bytes).render(new PageModel(1,1,List.of(image)));
            assertTrue(text.toString().contains("base64,"+java.util.Base64.getEncoder().encodeToString(bytes)+"\""));
        }
    }
}
