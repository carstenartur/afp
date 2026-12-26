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
}
