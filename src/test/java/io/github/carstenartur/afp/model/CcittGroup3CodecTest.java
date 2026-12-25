package io.github.carstenartur.afp.model;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CcittGroup3CodecTest {
    private static byte[] bits(String value) {
        byte[] result=new byte[(value.length()+7)/8];
        for(int i=0;i<value.length();i++) if(value.charAt(i)=='1') result[i/8]|=(byte)(128 >>> (i%8));
        return result;
    }
    @Test void decodesOneDimensionalWhiteAndBlackRuns() throws IOException {
        String eol="000000000001";
        // White run 4 (1011), black run 4 (011).
        var raster=new CcittGroup3Codec(true,false,false).decode(bits(eol+"1011"+"011"),8,1,8);
        assertArrayEquals(new int[]{-1,-1,-1,-1,0xff000000,0xff000000,0xff000000,0xff000000},raster.argb());
    }
    @Test void decodesTwoDimensionalRepeatedRow() throws IOException {
        String eol="000000000001";
        // First line 1D, second line repeats both transitions using vertical-zero codes.
        var raster=new CcittGroup3Codec(true,true,false).decode(bits(eol+"1"+"1011"+"011"+eol+"0"+"11"),8,2,16);
        int[] row={-1,-1,-1,-1,0xff000000,0xff000000,0xff000000,0xff000000};
        assertArrayEquals(row,java.util.Arrays.copyOfRange(raster.argb(),0,8));
        assertArrayEquals(row,java.util.Arrays.copyOfRange(raster.argb(),8,16));
    }
}
