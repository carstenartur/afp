package io.github.carstenartur.afp;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AfpParserTest {
    private static InputStream fields(int... ids) throws IOException {
        var out = new ByteArrayOutputStream();
        for (int id : ids) new StructuredField(id, 0, 0, new byte[0]).write(out);
        return new ByteArrayInputStream(out.toByteArray());
    }
    @Test void dispatchesEventsInOrder() throws IOException {
        var events = new ArrayList<String>();
        new AfpParser().parse(fields(0xd3a8a8, 0xd3a8af, 0xd3eeee, 0xd3a9af, 0xd3a9a8),
                new AfpListener() {
                    @Override public void beginDocument() { events.add("document"); }
                    @Override public void beginPage() { events.add("page"); }
                    @Override public void field(StructuredField f) { events.add(Integer.toHexString(f.identifier())); }
                    @Override public void endPage() { events.add("/page"); }
                    @Override public void endDocument() { events.add("/document"); }
                });
        assertEquals(List.of("document", "d3a8a8", "page", "d3a8af", "d3eeee", "d3a9af", "/page", "d3a9a8", "/document"), events);
    }
    @Test void nestedPageGroups() throws IOException {
        var events = new ArrayList<String>();
        new AfpParser().parse(fields(0xd3a8a8, 0xd3a8ad, 0xd3a8ad, 0xd3a8af,
                0xd3a9af, 0xd3a9ad, 0xd3a9ad, 0xd3a9a8), new AfpListener() {
            @Override public void beginPageGroup() { events.add("group"); }
            @Override public void endPageGroup() { events.add("/group"); }
            @Override public void beginPage() { events.add("page"); }
        });
        assertEquals(List.of("group", "group", "page", "/group", "/group"), events);
    }
    @Test void rejectsUnclosedGroup() throws IOException {
        var input = fields(0xd3a8a8, 0xd3a8ad, 0xd3a9a8);
        assertThrows(IOException.class, () -> new AfpParser().parse(input, new AfpListener() {}));
    }
    @Test void rejectsUnclosedPage() throws IOException {
        var input = fields(0xd3a8a8, 0xd3a8af, 0xd3a9a8);
        assertThrows(IOException.class, () -> new AfpParser().parse(input, new AfpListener() {}));
    }
}
