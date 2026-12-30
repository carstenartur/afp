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
    private final io.github.carstenartur.document.Page.CmykProfile source;

    @Override public io.github.carstenartur.document.Page.CmykProfile sourceProfile() { return source; }

    IccCmykTransform(byte[] data) throws IOException {
        if (data.length<132 || data.length>16_777_216 || ByteBuffer.wrap(data).getInt()!=data.length)
            throw new IOException("Invalid CMYK profile length");
        try {
            data=data.clone();
            source=new io.github.carstenartur.document.Page.CmykProfile(data);
            var profile=ICC_Profile.getInstance(data);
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
        // Color conversion is pointwise. Flatten wide rows into bounded batches.
        int[] pixels=new int[width*height];
        int capacity=Math.min(16384,pixels.length);
        var input=Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE,capacity,1,4,null);
        var output=Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE,capacity,1,3,null);
        byte[] packed=new byte[capacity*4];
        try {
            for (int start=0;start<pixels.length;start+=capacity) {
                int count=Math.min(capacity,pixels.length-start);
                if (count<capacity) {
                    input=input.createWritableChild(0,0,count,1,0,0,null);
                    output=output.createWritableChild(0,0,count,1,0,0,null);
                }
                for (int c=0;c<4;c++)
                    for (int i=0;i<count;i++) packed[4*i+c]=planes[c][start+i];
                input.setDataElements(0,0,count,1,packed);
                synchronized (conversion) { conversion.filter(input,output); }
                output.getDataElements(0,0,count,1,packed);
                for (int i=0;i<count;i++) pixels[start+i]=0xff000000
                        | (packed[3*i]&255)<<16 | (packed[3*i+1]&255)<<8 | (packed[3*i+2]&255);
            }
        } catch (IllegalArgumentException | ProfileDataException | CMMException e) {
            throw new IOException("CMYK ICC conversion failed",e);
        }
        return pixels;
    }
}
