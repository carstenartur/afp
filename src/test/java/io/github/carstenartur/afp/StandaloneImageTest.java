package io.github.carstenartur.afp;

import static org.junit.jupiter.api.Assertions.*;
import io.github.carstenartur.afp.model.DocumentLimits;
import java.io.*;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class StandaloneImageTest {
    private static void write(OutputStream out, int id, String bytes) throws IOException {
        new StructuredField(id,0,0,HexFormat.of().parseHex(bytes)).write(out);
    }

    private static ByteArrayInputStream image(String length, String pixels, String trailer, String name)
            throws IOException {
        var out = new ByteArrayOutputStream();
        write(out,0xd3a8fb,"c1c2c3c4c5c6c7c8");
        write(out,0xd3eefb,"70009101ff940900096009600008000195020301960101fe92" + length);
        write(out,0xd3eefb,pixels);
        write(out,0xd3eefb,trailer);
        write(out,0xd3a9fb,name);
        return new ByteArrayInputStream(out.toByteArray());
    }

    @Test void decodeOneStandaloneObjectAndRequireEndOfInput() throws IOException {
        var reader = new AfpPageReader();
        var result = reader.readImage(image("0001","80","93007100","ffff"));
        assertEquals(8,result.pixelWidth());
        assertEquals(1,result.pixelHeight());
        assertNotEquals(result.pixel(0),result.pixel(1));
        assertThrows(IOException.class, () -> reader.readImage(image("0001","80","93007100","0102030405060708")));
        var pair = new SequenceInputStream(image("0001","80","93007100",""),image("0001","80","93007100",""));
        assertThrows(IOException.class, () -> reader.readImage(pair));
    }

    @Test void repairingAZeroLengthIsExplicitAndChecksDimensionsAndTrailer() throws IOException {
        var reader = new AfpPageReader();
        assertThrows(IOException.class, () -> reader.readImage(image("0000","80","93007100","")));
        var strict = reader.readImage(image("0001","80","93007100",""));
        var result = reader.recoverBilevelImage(image("0000","80","93007100",""));
        assertArrayEquals(strict.argb(),result.argb());
        assertThrows(IOException.class, () -> reader.recoverBilevelImage(image("0001","80","93007100","")));
        assertThrows(IOException.class, () -> reader.recoverBilevelImage(image("0000","8000","93007100","")));
        assertThrows(IOException.class, () -> reader.recoverBilevelImage(image("0000","","93007100","")));
        assertThrows(IOException.class, () -> reader.recoverBilevelImage(image("0000","80","9300","")));
        var limited = new AfpPageReader(new DocumentLimits(7,1024));
        assertThrows(IOException.class, () -> limited.recoverBilevelImage(image("0000","80","93007100","")));
    }

    private void form(String constant, String offset) throws IOException {
        var out = new ByteArrayOutputStream();
        write(out,0xd3a8cd,"");
        write(out,0xd3a8cc,"c1c2c3c4c5c6c7c8");
        write(out,0xd3a8c5,"");
        write(out,0xd3a6c5,constant);
        write(out,0xd3acaf,offset);
        write(out,0xd3a688,"00000960096000070000090000000000");
        write(out,0xd3a288,"000100010001");
        write(out,0xd3a788,"01ff0e00");
        write(out,0xd3a788,"02ff0e00");
        write(out,0xd3a9c5,"");
        write(out,0xd3a9cc,"");
        write(out,0xd3a9cd,"");
        var library = AfpResourceLibrary.read(new ByteArrayInputStream(out.toByteArray()));
        out.reset();
        write(out,0xd3a8a8,"");
        write(out,0xd3abcc,"c1c2c3c4c5c6c7c8");
        write(out,0xd3a9a8,"");
        new AfpPageReader().read(new ByteArrayInputStream(out.toByteArray()), p -> fail("Spurious page"), library);
    }

    @Test void aStandaloneMapProvidesMediumNamesWithoutInventingPages() throws IOException {
        form("000100ff","000000000000");
        assertThrows(IOException.class, () -> form("000100fe","000000000000"));
        assertThrows(IOException.class, () -> form("000100ff","000000000001"));
    }
}
