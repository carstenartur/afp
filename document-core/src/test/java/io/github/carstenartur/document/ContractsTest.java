package io.github.carstenartur.document;

import io.github.carstenartur.document.font.UnicodeCmap;
import io.github.carstenartur.document.pdf.PdfObjects;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ContractsTest {
    @Test void fullAndByteCmapsAgreeAndRespectSupplementaryPlanes() {
        byte[] cmap=ByteBuffer.allocate(52).putInt(1).putInt(0x0003000a).putInt(12)
                .putInt(12<<16).putInt(40).putInt(0).putInt(2)
                .putInt(65).putInt(67).putInt(5)
                .putInt(0x1f680).putInt(0x1f681).putInt(12).array();
        int[] bytes=new int[256];
        UnicodeCmap.decodeBytes(cmap,bytes);
        var unicode=new UnicodeCmap(cmap);
        for(int i=0;i<256;i++) assertEquals(bytes[i],unicode.glyph(i));
        assertEquals(7,bytes[67]);
        assertEquals(13,unicode.glyph(0x1f681));
        cmap[51]=(byte)255;
        cmap[50]=(byte)255;
        assertThrows(IllegalArgumentException.class,()->new UnicodeCmap(cmap));
    }

    @Test void oversizedJpegCannotWrapTheSampleBudget() {
        var decoder = new io.github.carstenartur.document.raster.PortableJpegDecoder();
        var error=assertThrows(IllegalArgumentException.class, () ->
                decoder.decode(new byte[0],Integer.MAX_VALUE,Integer.MAX_VALUE,4,-1));
        assertTrue(error.getMessage().contains("limitcheck"));
    }

    @Test void incompletePdfCannotBeFinishedOrExtended() throws Exception {
        var writer=new PdfObjects(new ByteArrayOutputStream(),null,null,4096,6,false);
        writer.reserve();
        int page=writer.reserve();
        writer.object(page,"<< /Type /Page /Parent 2 0 R >>");
        writer.page(page);
        assertThrows(IllegalStateException.class,()->writer.finish(null));
        assertThrows(IllegalStateException.class,writer::reserve);
        assertThrows(IllegalStateException.class,()->writer.finish(null));
    }
}
