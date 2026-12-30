// SPDX-License-Identifier: MIT
package io.github.carstenartur.ppml;

import java.io.IOException;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

final class PpmlProfileTest {
    static final String ONE = PpmlInputTest.HEAD + """
            <JOB><PAGE_DESIGN TrimBox='0 0 120 90'/><DOCUMENT Label='a'><PAGE>
            <MARK Position='4 6'><OBJECT Position='1 2'>
            <SOURCE Dimensions='10 20' Format='image/jpeg'><EXTERNAL_DATA Src='logo.jpg'/></SOURCE>
            </OBJECT></MARK></PAGE></DOCUMENT></JOB></PPML>""";
    static void validate(String xml) throws IOException {
        PpmlProfile.check(PpmlInputTest.read(xml.getBytes(UTF_8)).root());
    }
    @Test void declaredCountsAndHints() throws Exception {
        String counted=ONE.replace("<JOB>","<JOB DocumentCount='+1'>")
                .replace("<DOCUMENT ","<DOCUMENT PageCount='1' ")
                .replace("Src=", "SourceUsage='Multiple' Src=");
        validate(counted);
        assertThrows(IOException.class, () -> validate(counted.replace("+1","0")));
        assertThrows(IOException.class, () -> validate(counted.replace("Count='1'","Count='2'")));
        assertThrows(IOException.class, () -> validate(counted.replace("+1","1.0")));
        assertThrows(IOException.class, () -> validate(ONE.replace("Src=", "SourceUsage='Other' Src=")));
    }

    @Test void bleedContainsTrimAndExponentsAreAccepted() throws Exception {
        String design=ONE.replace("TrimBox=", "BleedBox='-2 -3 1.21e+2 9.0E1' TrimBox=");
        validate(design);
        validate(design.replace("-2 -3 1.21e+2 9.0E1", "0 0 120 90"));
        for (String invalid : new String[]{"1 0 120 90","0 1 120 90","0 0 119 90","0 0 120 89"}) {
            var ex=assertThrows(IOException.class, () -> validate(ONE.replace("TrimBox=",
                    "BleedBox='"+invalid+"' TrimBox=")));
            assertTrue(ex.getMessage().contains("7.7.4.2"));
        }
        assertThrows(IOException.class, () -> validate(design.replace("1.21e+2","1.21e+400")));
    }
    @Test void syntaxAndSemanticLocations() throws Exception {
        validate(ONE);
        for (String[] bad : new String[][]{
            {"Position='4 6'", "Position='NaN 1'", "§7.9"},
            {"Dimensions='10 20'", "Dimensions='0 20'", "§7.14"},
            {"0 0 120 90", "0 0 0 90", "§7.7"},
            {"Version='3.0'", "Version='2.2'", "§7.3"},
            {"<PAGE>", "<PAGE><SOFTMASK/>", "§7.6"},
            {"<JOB>", "<JOB><DOCUMENT/>", "§7.4"},
            {"<MARK ", "<MARK BlendMode='Darken' ", "§7.9"},
            {"<PAGE>", "<PAGE>unexpected", "§7.6"},
            {"<OBJECT ", "<OBJECT><SOURCE/></OBJECT><OBJECT ", "§7.13"}}) {
            var ex = assertThrows(IOException.class, () -> validate(ONE.replace(bad[0],bad[1])));
            assertTrue(ex.getMessage().contains(bad[2]+" at "),ex.getMessage());
        }
    }
}
