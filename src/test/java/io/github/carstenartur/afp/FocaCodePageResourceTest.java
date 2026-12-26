package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocaCodePageResourceTest {
    @Test void requiresControlAndIndexAndPreservesMetadata() throws IOException {
        var builder = new FocaCodePageResource.Builder();
        byte[] control = new byte[13];
        byte[] index = new byte[10];
        byte[] id = "GLYPH001".getBytes(Charset.forName("IBM500"));
        System.arraycopy(id, 0, control, 0, 8);
        System.arraycopy(id, 0, index, 0, 8);
        control[9] = 10;
        index[8] = (byte) 128;
        index[9] = 65;
        assertThrows(IOException.class, () -> builder.index(index));
        assertThrows(IOException.class, builder::finish);
        builder.control(control);
        assertThrows(IOException.class, () -> builder.control(control));
        assertThrows(IOException.class, builder::finish);
        builder.index(index);
        var resource = builder.finish();
        assertEquals("GLYPH001", resource.control().defaultGlyphId());
        assertEquals(128, resource.lookup(65).orElseThrow().usageFlags());
        assertTrue(resource.lookup(66).isEmpty());
    }

    @Test void preservesHighByteAndRejectsShortOrConflictingCodes() throws IOException {
        var builder=new FocaCodePageResource.Builder();
        byte[] group=java.util.Arrays.copyOf("GLYPH001".getBytes(Charset.forName("IBM500")),11);
        byte[] control=java.util.Arrays.copyOf(group,13);
        control[9]=11;
        builder.control(control);
        group[9]=65;
        group[10]=(byte)255;
        builder.index(group);
        group[9]=(byte)254;
        builder.index(group);
        assertThrows(IOException.class,()->builder.index(group));
        var page=builder.finish();
        assertEquals(2,page.entries().size());
        assertTrue(page.lookup(0xfeff).isPresent());
        assertArrayEquals(new int[]{0x41ff,0xfeff},page.codes(new byte[]{65,-1,-2,-1}));
        assertThrows(IOException.class,()->page.codes(new byte[]{65}));
        var descriptor=new FocaCodePageDescriptor("",2,0,0,java.util.OptionalInt.of(0x6100));
        assertThrows(IOException.class,()->descriptor.validateCount(page));
    }

    @Test void countedUnicodeMappingsPreserveSequencesAndDefault() throws IOException {
        for (int format:new int[]{254,255}) {
            var id="GLYPH001".getBytes(Charset.forName("IBM500"));
            var builder=new FocaCodePageResource.Builder();
            var control=java.nio.ByteBuffer.allocate(17).put(id).put((byte)0).put((byte)format)
                    .put(new byte[3]).putInt(0x1f642).array();
            builder.control(control);
            var buffer=java.nio.ByteBuffer.allocate(64);
            for (int i=0;i<2;i++) {
                buffer.put(id).put((byte)0);
                if (format==255) buffer.put((byte)0xaa);
                buffer.put((byte)i).put((byte)(i==0?3:0));
                if (i==0) buffer.putInt(0x75).putInt(0x308).putInt(0x1f680);
            }
            byte[] data=java.util.Arrays.copyOf(buffer.array(),buffer.position());
            builder.index(data);
            var page=builder.finish();
            int base=format==255?0xaa00:0;
            assertEquals("u\u0308🚀",page.unicode(base));
            assertEquals("",page.unicode(base+1));
            assertEquals("🙂",page.unicode(base+2));
            assertThrows(IOException.class,()->builder.index(java.util.Arrays.copyOf(data,data.length-1)));
            for (int invalid:new int[]{0xd800,0xdfff,0x110000,-1}) {
                java.nio.ByteBuffer.wrap(control).putInt(13,invalid);
                assertThrows(IOException.class,()->FocaCodePageControl.parse(control));
                java.nio.ByteBuffer.wrap(data).putInt(format==254?11:12,invalid);
                assertThrows(IOException.class,()->FocaCodePageIndex.parse(data,format));
            }
        }
    }
}
