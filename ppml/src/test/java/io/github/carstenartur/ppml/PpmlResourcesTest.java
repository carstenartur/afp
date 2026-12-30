// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlResourcesTest {
    static final String ONE=PpmlProfileTest.ONE;
    static final String IMAGE="<EXTERNAL_DATA Src='logo.jpg'/>";
    static final String OBJECT=ONE.substring(ONE.indexOf("<OBJECT"), ONE.indexOf("</OBJECT>")+9);
    static final String DEF="<REUSABLE_OBJECT>"+OBJECT+"<OCCURRENCE_LIST><OCCURRENCE Name='a'/>"
            +"</OCCURRENCE_LIST></REUSABLE_OBJECT>";
    static final String REF="<OCCURRENCE_REF Ref='a'/>";
    static final String REUSED=ONE.replace(OBJECT, REF+REF).replace("<JOB>",DEF+"<JOB>");
    static PpmlJob read(String xml) throws IOException {
        return PpmlJob.read(new ByteArrayInputStream(xml.getBytes(UTF_8)),
                Map.of("logo.jpg",new byte[]{1,2},"a b",new byte[]{3}));
    }
    @Test void bindsWithoutExpansion() throws Exception {
        var job=read(REUSED);
        assertEquals(2,job.references());
        assertEquals(1,job.uniqueSources());
        assertEquals(2,job.pages().getFirst().sources());
        assertThrows(IOException.class,()->read(ONE.replace(OBJECT,REF)));
        assertThrows(IOException.class,()->read(REUSED.replace(DEF,DEF+DEF)));
        assertThrows(IOException.class,()->read(REUSED.replace(DEF,"").replace("</PAGE>",DEF+"</PAGE>")));
        String privateDefinition=ONE.replace(OBJECT,REF).replace("<PAGE>",DEF+"<PAGE>");
        assertThrows(IOException.class,()->read(privateDefinition.replace("</JOB>",
                "<DOCUMENT><PAGE><MARK Position='0 0'>"+REF+"</MARK></PAGE></DOCUMENT></JOB>")));
    }
    @Test void docSetAndJobAreScopeAliases() throws Exception {
        String xml=ONE.replace(OBJECT, REF).replace("<DOCUMENT ",
                DEF.replace("Name='a'", "Name='a' Scope='DocSet'")+"<DOCUMENT ");
        assertEquals(1, read(xml).references());
        assertEquals(1, read(xml.replace("JOB","DOCUMENT_SET").replace("DocSet","Job")).references());
        assertThrows(IOException.class, () -> read(REUSED.replace("Name='a'", "Name='a' Scope='Job'")));
    }
    @Test void localBytesOnly() throws Exception {
        for (String bad : List.of("file:/tmp/logo.jpg","https://example.org/a","logo.JPG","%2e%2e/x",
                "a%5Cb","//server/f","x?y","x#y","other.jpg"))
            assertThrows(IOException.class,()->read(ONE.replace("logo.jpg",bad)));
        var merged=read(ONE.replace(IMAGE,IMAGE+"<EXTERNAL_DATA Src='./a%20b'/>"));
        assertArrayEquals(new byte[]{1,2,3},merged.assets.values().iterator().next());
        assertThrows(IOException.class,()->read(ONE.replace("Src=","Checksum='00' Src=")));
        String data=ONE.replace("<JOB>","<REUSABLE_INTERNAL_DATA Name='logo' Encoding='Base64' "
                +"Format='image/jpeg'> A Q I = </REUSABLE_INTERNAL_DATA><JOB>")
                .replace(IMAGE,"<INTERNAL_DATA_REF Ref='logo'/>");
        assertArrayEquals(new byte[]{1,2},read(data).assets.values().iterator().next());
        assertThrows(IOException.class,()->read(data.replace("A Q","A *")));
    }
}
