// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

class NopProfileTest {
    private static final Charset EBCDIC = Charset.forName("IBM273");
    private static final AfpScanner.Scope GROUP =
            new AfpScanner.Scope(1,List.of(1),0,0,List.of(0xd3a8a8,0xd3a8ad));

    private static NopDecoder profile(String settings) throws IOException {
        var config = "name=Archive\n" + settings;
        return NopProfile.load(new ByteArrayInputStream(config.getBytes(StandardCharsets.UTF_8))).decoder();
    }

    private static AfpScanner.Entry nop(int ordinal, AfpScanner.Scope scope, byte[] payload) {
        return new AfpScanner.Entry(ordinal==1 ? 0L : 18L,ordinal,scope,new StructuredField(0xd3eeee,0,0,payload));
    }

    private static AfpScanner.Entry text(String payload) {
        return nop(1,GROUP,payload.getBytes(StandardCharsets.UTF_8));
    }

    private static NopDecoder.Value value(String name, String content) {
        return new NopDecoder.Value("Archive",name,content);
    }

    @Test void fixedUsesByteOffsetsCodePageAndContainer() throws IOException {
        var decoder = profile("""
                format=fixed
                signature=ARC
                encoding=IBM273
                scope=PAGE_GROUP
                fields=id:3:4,date:7:8:yyyyMMdd
                """);
        byte[] data = "ARCÖ12320240229".getBytes(EBCDIC);
        assertEquals(List.of(value("id","Ö123"),value("date","2024-02-29")),decoder.decode(nop(1,GROUP,data)));
        var page = new AfpScanner.Scope(1,List.of(1),1,0,List.of(0xd3a8a8,0xd3a8ad,0xd3a8af));
        assertEquals(List.of(),decoder.decode(nop(2,page,data)));
        assertEquals(List.of(),decoder.decode(text("ARCwrong_encoding")));
        for (String invalid : List.of("ARC","ARCX12320230229"))
            assertThrows(IOException.class,() -> decoder.decode(nop(3,GROUP,invalid.getBytes(EBCDIC))));
    }

    @Test void duplicatePairsOrderStrictEncodingAndIntroducer() throws IOException {
        var decoder = profile("format=pairs\nsignatureHex=4142\n");
        var field = new StructuredField(0xd3eeee,0x88,0,
                "\002XABa=1;a=2;b=c=d\001".getBytes(StandardCharsets.UTF_8));
        assertEquals(List.of(value("a","1"),value("a","2"),value("b","c=d")),
                decoder.decode(new AfpScanner.Entry(0,1,GROUP,field)));
        assertThrows(IOException.class,() -> decoder.decode(text("ABfirst=ok;second")));
        assertThrows(IOException.class,() -> decoder.decode(nop(2,GROUP,new byte[]{65,66,97,61,(byte)255})));
    }

    @Test void columnCountsAndBinaryLengths() throws IOException {
        var columns = profile("format=delimited\ncolumns=a,b,c\n");
        assertEquals(List.of(value("a","10"),value("b",""),value("c","30")),columns.decode(text("10||30")));
        assertThrows(IOException.class,() -> columns.decode(text("10|20")));
        var tlv = profile("format=tlv\n");
        assertEquals(List.of(value("01","ff00"),value("02","")),tlv.decode(
                nop(1,GROUP,HexFormat.of().parseHex("010002ff00020000"))));
        assertThrows(IOException.class,() -> tlv.decode(nop(1,GROUP,new byte[]{1,0,1})));
    }

    @Test void partsRequireSequentialFieldsSameScopeAndCompletion() throws IOException {
        var decoder = profile("format=pairs\nsignature=S\nmultipart=true\n");
        var first = text("S\001\002key=va");
        byte[] second = "S\002\002lue".getBytes(StandardCharsets.UTF_8);
        assertEquals(List.of(),decoder.decode(first));
        assertEquals(List.of(value("key","value")),decoder.decode(nop(2,GROUP,second)));
        decoder.finish();
        decoder.decode(first);
        assertThrows(IOException.class,() -> decoder.decode(nop(3,GROUP,second)));
        decoder.decode(first);
        var other = new AfpScanner.Scope(1,List.of(2),0,0,GROUP.domains());
        assertThrows(IOException.class,() -> decoder.decode(nop(2,other,second)));
        decoder.decode(first);
        assertThrows(IOException.class,decoder::finish);
    }

    @Test void infoprintLevelZero() throws IOException {
        var decoder = NopProfile.infoPrintXt().decoder();
        var ebcdic = Charset.forName("IBM500");
        var bytes = "AIOX2AFP\0\0XRXCDJDE\0\0\003ABC".getBytes(ebcdic);
        var values = decoder.decode(nop(1,GROUP,bytes));
        assertEquals("XRXCDJDE",values.getFirst().name());
        assertEquals("ABC",values.getFirst().value());
        assertEquals(List.of(),decoder.decode(text("AIOX2AFP")));
        bytes[20] = 4;
        assertThrows(IOException.class,() -> decoder.decode(nop(1,GROUP,bytes)));
        bytes[8] = 1;
        assertThrows(IOException.class,() -> decoder.decode(nop(1,GROUP,bytes)));
    }

    @Test void structuredDocumentsAreBoundedAndDoNotExpandEntities() throws IOException {
        var xml = profile("format=xml");
        assertEquals(List.of(value("/a/b","1"),value("/a/b","2")),xml.decode(text("<a><b>1</b><b>2</b></a>")));
        assertThrows(IOException.class,() -> xml.decode(text(
                "<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///unreachable'>]><a>&x;</a>")));
        var json = profile("format=json");
        assertEquals(List.of(value("/a/0","true"),value("/a/1","2.1e-3"),value("/a/2","ac")),
                json.decode(text("{\"a\":[true,2.1e-3,\"a\\u0063\"]}")));
        for (var broken : List.of("[01]", "[,]", "{\"a\":2}3", "[".repeat(40)+"]".repeat(40)))
            assertThrows(IOException.class,() -> json.decode(text(broken)));
    }

    @Test void unusableProfilesAndExcessiveOutputsFailClosed() throws IOException {
        for (String p : List.of("format=invalid", "format=json\nencodng=UTF-8", "format=tlv\nsignatureHex=aa1",
                "format=fixed\nfields=x:0:-1", "format=fixed\nfields=x:0:1:z", "format=delimited",
                "format=pairs\nseparator==", "format=pairs\nencoding=ASCII\nsignature=Ö", "format=xml\nmultipart=T"))
            assertThrows(IOException.class, () -> profile(p));
        assertThrows(IOException.class,() -> NopProfile.load(new ByteArrayInputStream(new byte[65537])));
        var decoder = profile("format=pairs");
        assertThrows(IOException.class,() -> decoder.decode(text("n=v;".repeat(1024)+"n=v")));
        assertThrows(IOException.class,() -> decoder.decode(text("k".repeat(1025)+"=v")));
        assertEquals(List.of(value("a","b")),decoder.decode(text("a=b")));
    }

    @Test void xtHeaderTextAndResource() throws IOException {
        var decoder = NopProfile.infoPrintXt().decoder();
        var header = xt("CTLHEADR",192,"");
        assertEquals(List.of("true","true"),decoder.decode(header).stream().map(NopDecoder.Value::value).toList());
        var message = decoder.decode(xt("XRXOTEXT",128,"Tray B"));
        assertEquals("Tray B",message.getFirst().value());
        assertEquals("true",message.getLast().value());
        assertEquals("0000",decoder.decode(xt("AFPRLEVL",0,"\0\0")).getFirst().value());
        assertEquals("c1c2",decoder.decode(xt("XRXHCINK",0,"AB")).getFirst().value());
        assertThrows(IOException.class,() -> decoder.decode(xt("AFPRLEVL",0,"")));
        assertThrows(IOException.class,() -> decoder.decode(xt("CTLHEADR",0,"A")));
        assertThrows(IOException.class,() -> decoder.decode(xt("UNKNOWN ",0,"")));
    }

    private static AfpScanner.Entry xt(String keyword, int flags, String data) {
        byte[] bytes = ("AIOX2AFP\0\0"+keyword+"\0\0\0"+data).getBytes(Charset.forName("IBM500"));
        bytes[18]=(byte)flags;
        bytes[20]=(byte)data.length();
        return nop(1,GROUP,bytes);
    }

    @Test void escapedPathsAttributesAndSensitiveParseErrors() throws IOException {
        var decoder = profile("format=json");
        assertEquals(List.of(value("/~1~0","🚂"),value("/~1~0","null")),
                decoder.decode(text("{\"/~\":\"\\ud83d\\ude82\",\"/~\":null}")));
        var malformed = assertThrows(IOException.class,() -> decoder.decode(text("{\"secret\":\"\\ud83d\"}")));
        assertFalse(malformed.getMessage().contains("secret"));
        var xml = profile("format=xml");
        assertEquals(List.of(value("/a/@id","1"),value("/a","one & two")),
                xml.decode(text("<a id='1'>one &amp; two</a>")));
        assertThrows(IOException.class,() -> xml.decode(text("<a>".repeat(34)+"</a>".repeat(34))));
    }
}
