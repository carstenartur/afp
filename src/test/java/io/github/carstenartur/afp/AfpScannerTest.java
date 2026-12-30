package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class AfpScannerTest {
    static byte[] stream(int... ids) throws IOException {
        var out = new ByteArrayOutputStream();
        for (int id : ids) new StructuredField(id,0,0,new byte[0]).write(out);
        return out.toByteArray();
    }
    @Test void boundedRecoveryOnlyOnRequest() throws IOException {
        var out = new ByteArrayOutputStream();
        out.write(stream(0xd3a8a8));
        out.write(new byte[]{90,0,3,1,2,3,4,0,0});
        out.write(stream(0xd3eeee,0xd3a9a8));
        for (var mode : List.of(AfpScanner.Mode.STRICT,AfpScanner.Mode.COMPATIBLE))
            assertThrows(IOException.class,()->AfpScanner.scan(new ByteArrayInputStream(out.toByteArray()),mode,e->{},d->{}));
        var entries = new ArrayList<AfpScanner.Entry>();
        var diagnostics = new ArrayList<AfpScanner.Diagnostic>();
        AfpScanner.scan(new ByteArrayInputStream(out.toByteArray()),AfpScanner.Mode.RECOVERY,entries::add,diagnostics::add);
        assertEquals(3,entries.size());
        assertEquals(18,entries.get(1).offset());
        assertEquals(9,diagnostics.getFirst().offset());
        assertEquals(9,diagnostics.getFirst().skippedBytes());
        assertThrows(IOException.class,()->AfpScanner.scan(new ByteArrayInputStream(new byte[70000]),
                AfpScanner.Mode.RECOVERY,entries::add,diagnostics::add));
    }
    @Test void optionalValidationAndLocations() throws IOException {
        byte[] fields=stream(0xd3a8a8,0xd3a8ad,0xd3a8af,0xd31111,0xd3a9af,0xd3a9a8);
        var entries = new ArrayList<AfpScanner.Entry>();
        var diagnostics = new ArrayList<AfpScanner.Diagnostic>();
        AfpScanner.scan(new ByteArrayInputStream(fields),AfpScanner.Mode.COMPATIBLE,entries::add,diagnostics::add);
        assertEquals(6,entries.size());
        assertEquals(27,entries.get(3).offset());
        assertEquals(List.of(1),entries.get(3).scope().groups());
        assertEquals(1,entries.get(3).scope().page());
        assertTrue(diagnostics.size()>=2);
        assertThrows(IOException.class,()->AfpScanner.scan(new ByteArrayInputStream(fields),
                AfpScanner.Mode.STRICT,e->{},d->{}));
    }
    @Test void framingAndPayloadAreSeparate() throws IOException {
        var f = new StructuredField(0xd3eeee,0x88,0,new byte[]{2,77,65,66,2,2});
        assertArrayEquals(new byte[]{65,66},f.payload());
        assertEquals(6,f.body().length);
        assertArrayEquals(new byte[]{65},new StructuredField(0xd3eeee,8,0,new byte[]{65,0,3,0}).payload());
        for (byte[] bytes : List.of(new byte[]{},new byte[]{0},new byte[]{4,1},new byte[]{1,4}))
            assertThrows(IOException.class,()->new StructuredField(0xd3eeee,0x88,0,bytes).payload());
    }
}
