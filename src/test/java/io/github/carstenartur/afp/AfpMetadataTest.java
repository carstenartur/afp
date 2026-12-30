package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class AfpMetadataTest {
    private static void write(ByteArrayOutputStream out, int id, int flags, String data) throws IOException {
        new StructuredField(id,flags,0,HexFormat.of().parseHex(data)).write(out);
    }
    @Test void tagsAreScopedAndInheritedWithoutLeakingOrDeduplicating() throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(AfpScannerTest.stream(0xd3a8a8,0xd3a8ad));
        write(out,0xd3a090,0,"05020b00c105360000c2");
        out.write(AfpScannerTest.stream(0xd3a8ad));
        write(out,0xd3a090,0x20,"05020b00");
        write(out,0xd3a090,0,"c105360000c3");
        out.write(AfpScannerTest.stream(0xd3a8af,0xd3a9af,0xd3a9ad,0xd3a8af,0xd3a9af,0xd3a9ad,
                0xd3a8af,0xd3a9af,0xd3a9a8));
        var sources = new ArrayList<AfpMetadata.Item>();
        var pages = new ArrayList<List<String>>();
        AfpMetadata.read(new ByteArrayInputStream(out.toByteArray()),AfpScanner.Mode.COMPATIBLE,
                Charset.forName("IBM500"),new AfpMetadata.Sink() {
                    public void item(AfpMetadata.Item item) { sources.add(item); }
                    public void page(AfpScanner.Scope scope,List<AfpMetadata.Item> inherited) {
                        pages.add(inherited.stream().map(AfpMetadata.Item::value).toList());
                    }
                },d->{});
        assertEquals(2,sources.size());
        assertEquals(List.of(List.of("B","C"),List.of("B"),List.of()),pages);
    }

    @Test void preservesMalformedMetadataAndReportsOffset() throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(AfpScannerTest.stream(0xd3a8a8,0xd3a8ad));
        write(out,0xd3a090,0,"0000");
        write(out,0xd3eeee,0,"80ff");
        out.write(AfpScannerTest.stream(0xd3a9ad,0xd3a9a8));
        var items=new ArrayList<AfpMetadata.Item>();
        var notes=new ArrayList<AfpScanner.Diagnostic>();
        AfpMetadata.read(new ByteArrayInputStream(out.toByteArray()),AfpScanner.Mode.COMPATIBLE,
                Charset.forName("IBM500"),items::add,notes::add);
        assertEquals(18,notes.getFirst().offset());
        assertEquals(2,items.size());
        assertTrue(items.stream().allMatch(item -> item.name()==null));
        assertArrayEquals(new byte[]{-128,-1},items.getLast().entry().field().body());
    }
    @Test void decodeOnlyWithExplicitProfileAndKeepDuplicates() throws IOException {
        var out=new ByteArrayOutputStream();
        write(out,0xd3a8a8,0,"c4d6c3e4d4c5d5e30000");
        new StructuredField(0xd3eeee,0,0,"ID=1;ID=2".getBytes(StandardCharsets.UTF_8)).write(out);
        out.write(AfpScannerTest.stream(0xd3a9a8));
        var items=new ArrayList<AfpMetadata.Item>();
        AfpMetadata.read(new ByteArrayInputStream(out.toByteArray()),AfpScanner.Mode.STRICT,
                StandardCharsets.UTF_8,items::add,d->fail(d.message()));
        assertNull(items.removeFirst().name());
        NopDecoder decode=entry -> {
            var result=new ArrayList<NopDecoder.Value>();
            for (String part : new String(entry.field().payload(),StandardCharsets.UTF_8).split(";")) {
                var fields=part.split("=");
                result.add(new NopDecoder.Value("Customer",fields[0],fields[1]));
            }
            return result;
        };
        AfpMetadata.read(new ByteArrayInputStream(out.toByteArray()),AfpScanner.Mode.STRICT,
                StandardCharsets.UTF_8,List.of(decode),items::add,d->fail(d.message()));
        assertEquals(List.of("1","2"),items.stream().map(AfpMetadata.Item::value).toList());
        assertEquals(19,items.getFirst().entry().offset());
        assertFalse(items.toString().contains("Customer"));
    }
}
