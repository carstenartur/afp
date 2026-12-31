// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class AfpResourceSetTest {
    private static final String A="c1c2c3c4c5c6c7c8", B="c2c2c3c4c5c6c7c8", C="c3c2c3c4c5c6c7c8";
    private static StructuredField field(String hex) {
        return new StructuredField(Integer.parseInt(hex.substring(0,6),16),0,0,
                HexFormat.of().parseHex(hex.substring(6)));
    }
    private static void send(AfpResourceSet set,String... fields) throws IOException {
        for (String hex:fields) set.accept(field(hex));
    }
    private static ByteArrayInputStream stream(List<StructuredField> fields) throws IOException {
        var out=new ByteArrayOutputStream();
        for (var f:fields) f.write(out);
        return new ByteArrayInputStream(out.toByteArray());
    }
    private static void segment(AfpResourceSet set,String name) throws IOException {
        send(set,"d3a8ce"+name+"00000a21fb00000000000000","d3a85f"+name+"036501",
                "d3a95f"+name,"d3a9ce"+name);
    }
    @Test void followsOverlayToExternalSegmentAndOmitsUnrelatedSegment() throws IOException {
        var set=new AfpResourceSet();
        send(set,"d3a8c6"+A);
        segment(set,C);
        send(set,"d3a8ce"+A+"00000a21fc00000000000000","d3a8df"+C,"d3a8c9",
                "d3b15f0c00000000000000"+B,"d3a6af000009600960000700000900000000","d3a9c9",
                "d3af5f"+B+"000000000000","d3a9df"+C,"d3a9ce"+A,"d3a9c6"+A);
        assertTrue(set.required().isEmpty());
        send(set,"d3abd80012042402010c028400"+A,"d3afd8"+A+"000000000000");
        assertThrows(IOException.class,set::required);
        set.add(AfpResourceLibrary.read(stream(List.of(field("d3a85f"+B+"036501"),field("d3a95f"+B)))));
        var result=set.required();
        assertEquals(15,result.size());
        assertEquals(0xd3a8c6,result.getFirst().identifier());
        assertEquals(0xd3a9c6,result.getLast().identifier());
        assertEquals(2,result.stream().filter(f->f.identifier()==0xd3a8ce).count());
        assertThrows(UnsupportedOperationException.class,result::clear);
        AfpResourceLibrary.read(stream(result));
    }
    @Test void requiresImplicitFormMap() throws IOException {
        var set=new AfpResourceSet();
        send(set,"d3a8c6"+A,"d3a8ce"+A+"00000a21fe00000000000000","d3a8cd"+A,
                "d3a8cc"+B,"d3a288000100010000","d3a9cc"+B,"d3a9cd"+A,"d3a9ce"+A,"d3a9c6"+A);
        assertEquals(9,set.required().size());
        send(set,"d3abcc"+B);
        assertEquals(9,set.required().size());
        send(set,"d3abcc"+C);
        assertThrows(IOException.class,set::required);
    }

    @Test void codedFontRequiresBothPhysicalComponentsInAnyOrder() throws IOException {
        var set=new AfpResourceSet();
        send(set,"d3a8c6"+A,"d3a8ce"+A+"00000a214200000000000000",
                "d3a88a"+A,"d3a78a1901","d38c8a"+B+C+"00".repeat(9),"d3a98a"+A,"d3a9ce"+A,
                "d3a8ce"+C+"00000a214100000000000000","d3a887"+C,"d3a987"+C,"d3a9ce"+C,
                "d3a9c6"+A,"d3ab8a00120c028400"+A+"04240501");
        assertThrows(IOException.class,set::required);
        send(set,"d3a8c6"+B,"d3a8ce"+B+"00000a214000000000000000","d3a889"+B,"d3a989"+B,
                "d3a9ce"+B,"d3a9c6"+B);
        assertEquals(16,set.required().size());
        send(set,"d3ab8a001e0c028600"+B+"0c028500"+C+"04240502");
        assertEquals(16,set.required().size());
    }

    private static final String FONT="181000410000540006072b12000401013300000000000000";
    private static void objectFont(AfpResourceSet set,String outer,String member,String links) throws IOException {
        send(set,"d3a8c6"+outer,"d3a8ce"+outer+"00000a219200000000000000"+FONT+
                "0601000004b006020100"+member+links,"d3a892"+outer+FONT,"d3a992"+outer,
                "d3a9ce"+outer,"d3a9c6"+outer);
    }

    @Test void objectFontLinksUseMemberNamesAndRejectCycles() throws IOException {
        for (boolean cycle:List.of(false,true)) {
            var set=new AfpResourceSet();
            objectFont(set,A,"0041","06027e000042");
            send(set,"d3abc3003b0601000004b00602de0000410502be0001"+FONT+"108b002000f000000000000300010000");
            assertThrows(IOException.class,set::required);
            objectFont(set,B,"0042",cycle ? "06027e000041" : "");
            if (cycle) assertThrows(IOException.class,set::required);
            else assertEquals(10,set.required().size());
        }
    }

    private static final String IMAGE="d3afc3"+A+"00fb00000000000000002d00ffffffffffff01"
            +"094c02000004000002084b000002d002d0030420";

    @Test void noAlternateImageReferenceOrRemoteTagTargetCanEscapeTheSelection() throws IOException {
        for (String triplet:List.of("0c028400"+B,"04240203","030203","0002","05"))
            assertThrows(IOException.class,()->send(new AfpResourceSet(),IMAGE+triplet));
        String tag="d3a09005020b00c105360000c2";
        send(new AfpResourceSet(),tag,tag+"05020c00c4");
        for (String suffix:List.of("0c020d00"+A,"0c028700"+B,"0c028400"+C,"0302"))
            assertThrows(IOException.class,()->send(new AfpResourceSet(),tag+suffix));
    }

    @Test void checkedTagReferencesAcrossPhysicalFields() throws IOException {
        var set=new AfpResourceSet();
        var prefix=new StructuredField(0xd3a090,0x20,0,HexFormat.of().parseHex("05020b00"));
        set.accept(prefix);
        assertThrows(IOException.class,set::required);
        send(set,"d3a090c105360000c2");
        assertTrue(set.required().isEmpty());
        set.accept(new StructuredField(0xd3a090,0x20,0,HexFormat.of().parseHex("05020b00c105360000c20c02")));
        assertThrows(IOException.class,()->send(set,"d3a0908700"+A));
        var interrupted=new AfpResourceSet();
        interrupted.accept(prefix);
        assertThrows(IOException.class,()->send(interrupted,"d3eeee"));
    }

    @Test void imageAndSegmentCanShareANameButNeverSubstituteForEachOther() throws IOException {
        var set=new AfpResourceSet();
        send(set,"d3a8c6"+A);
        segment(set,A);
        send(set,"d3a9c6"+A,IMAGE);
        assertThrows(IOException.class,set::required);
        send(set,"d3a8c6"+A,"d3a8ce"+A+"00000a210600000000000000",
                "d3a8fb"+B,"d3a9fb"+B,"d3a9ce"+A,"d3a9c6"+A);
        assertEquals(6,set.required().size());
        assertEquals(0xd3a8fb,set.required().get(2).identifier());
    }

    @Test void failsClosedForDuplicateIncompleteOrUnknownData() throws IOException {
        var set=new AfpResourceSet();
        send(set,"d3a8c6"+A);
        segment(set,A);
        assertThrows(IOException.class,set::required);
        assertThrows(IOException.class,()->segment(set,A));
        for (String id:List.of("d3b18a","d3adc3","d3afaf","d3b490","d3ffff","d3abc301","d3afc3","d3abd8"))
            assertThrows(IOException.class,()->send(new AfpResourceSet(),id));
        assertThrows(IOException.class,()->send(new AfpResourceSet(),"d3a8c6"+A,"d3a9c6"+B));
    }
}
