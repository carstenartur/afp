package io.github.carstenartur.afp;

import java.awt.color.CMMException;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.awt.color.ProfileDataException;
import java.awt.image.ColorConvertOp;
import java.awt.image.DataBuffer;
import java.awt.image.Raster;
import java.io.IOException;
import java.nio.ByteBuffer;

/** A caller-selected source profile. No path or profile is resolved from document data. */
final class IccCmykTransform implements CmykTransform {
    private final ColorConvertOp conversion;

    IccCmykTransform(byte[] data) throws IOException {
        if (data.length<132 || data.length>16_777_216 || ByteBuffer.wrap(data).getInt()!=data.length)
            throw new IOException("Invalid CMYK profile length");
        try {
            var profile=ICC_Profile.getInstance(data.clone());
            if (profile.getColorSpaceType()!=ColorSpace.TYPE_CMYK
                    || (profile.getPCSType()!=ColorSpace.TYPE_XYZ && profile.getPCSType()!=ColorSpace.TYPE_Lab)
                    || (profile.getProfileClass()!=ICC_Profile.CLASS_INPUT
                        && profile.getProfileClass()!=ICC_Profile.CLASS_DISPLAY
                        && profile.getProfileClass()!=ICC_Profile.CLASS_OUTPUT))
                throw new IOException("Expected a CMYK device profile");
            conversion=new ColorConvertOp(new ICC_Profile[]{profile,ICC_Profile.getInstance(ColorSpace.CS_sRGB)},null);
        } catch (IllegalArgumentException | ProfileDataException | CMMException e) {
            throw new IOException("Invalid CMYK ICC profile",e);
        }
    }

    @Override public int[] convert(byte[][] planes,int width,int height) throws IOException {
        var input=Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE,width,height,4,null);
        var output=Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE,width,height,3,null);
        byte[] packed=new byte[width*4];
        for (int y=0;y<height;y++) {
            for (int c=0;c<4;c++)
                for (int x=0;x<width;x++) packed[4*x+c]=planes[c][y*width+x];
            input.setDataElements(0,y,width,1,packed);
        }
        try {
            synchronized (conversion) { conversion.filter(input,output); }
        } catch (IllegalArgumentException | ProfileDataException | CMMException e) {
            throw new IOException("CMYK ICC conversion failed",e);
        }
        int[] pixels=new int[width*height];
        for (int y=0;y<height;y++) {
            output.getDataElements(0,y,width,1,packed);
            for (int x=0;x<width;x++) pixels[y*width+x]=0xff000000
                    | (packed[3*x]&255)<<16 | (packed[3*x+1]&255)<<8 | (packed[3*x+2]&255);
        }
        return pixels;
    }
}
