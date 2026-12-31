// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;

import io.github.carstenartur.afp.model.FontResource;
import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AfpResourceAuditTest {
    @Test void tracksImplicitFallbackButRespectsExplicitReader() throws Exception {
        var charset=Charset.forName("IBM500");
        var line=new AfpFixtures.Line(4,25,"private".getBytes(charset));
        var page=new AfpFixtures.Page(720,720,128,72,List.of(line));
        byte[] bytes=AfpFixtures.document(List.of(page,page));
        String json=new AfpPrintInput().inspect(new ByteArrayInputStream(bytes),72,72);
        assertTrue(json.contains("IBM500"));
        assertTrue(json.contains("\"substituted\":true,\"pages\":2"));
        assertTrue(json.contains("\"mapped\":14,\"missing\":0"));
        assertFalse(json.contains("private"));

        var font=new FontResource("Monospaced",charset,10,Map.of());
        var configured=new AfpPrintInput(new AfpPageReader(font));
        String explicit=configured.inspect(new ByteArrayInputStream(bytes),72,72);
        assertFalse(explicit.contains("IBM500"));
        assertTrue(explicit.contains("\"substitutions\":[]"));
    }
}
