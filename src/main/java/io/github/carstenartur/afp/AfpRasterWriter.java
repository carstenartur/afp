// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpRgb.field;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Stream one document of raster pages. Submit consecutive full-width bands from
 * the top of each page. The caller owns the output and must discard any partial
 * document on failure. No seeking, retained pages or implicit stream closure.
 */
public final class AfpRasterWriter {
    public enum Compression { NONE, JPEG, CCITT_T6 }

    private enum State { EMPTY, DOCUMENT, PAGE, STOPPED }
    private final AfpWriter writer;
    private State state=State.EMPTY;
    private int width,height,dpi,row,pages;

    public AfpRasterWriter(OutputStream output) { writer=new AfpWriter(output); }

    public void begin() throws IOException {
        require(State.EMPTY);
        state=State.STOPPED;
        field(writer,0xd3a8a8,HexFormat.of().parseHex("c9d4c1c7c5c9d6400000")); // IMAGEIO
        state=State.DOCUMENT;
    }

    public void startPage(int width,int height,int dpi) throws IOException {
        require(State.DOCUMENT);
        if (width<1 || height<1 || width>16384 || height>16384 || dpi<1 || dpi>1200 || pages>=100_000)
            throw new IOException("Invalid raster page or page limit");
        state=State.STOPPED;
        field(writer,0xd3a8af);
        field(writer,0xd3a8c9);
        field(writer,0xd3a6af,AfpRgb.geometry(width,height,dpi));
        field(writer,0xd3a9c9);
        this.width=width;
        this.height=height;
        this.dpi=dpi;
        row=0;
        state=State.PAGE;
    }

    /**
     * At most 128 rows and one million pixels. The first band's top is zero.
     * Raw bands support black/white, 8-bit gray, RGB and 8-bit CMYK. JPEG
     * accepts gray or RGB. CCITT T.6 requires binary black/white samples.
     */
    public void band(BufferedImage image,int top,Compression compression,float quality) throws IOException {
        require(State.PAGE);
        int h=image.getHeight();
        if (image.getWidth()!=width || row!=top || h>height-row || h>128 || width*h>1_000_000)
            throw new IOException("Invalid AFP raster band extent");
        var colors=image.getColorModel();
        boolean cmyk=colors.getColorSpace().getType()==ColorSpace.TYPE_CMYK;
        boolean gray=image.getType()==BufferedImage.TYPE_BYTE_GRAY;
        boolean binary=image.getType()==BufferedImage.TYPE_BYTE_BINARY;
        if (compression==null || colors.hasAlpha()
                || !gray && !cmyk && !binary && image.getType()!=BufferedImage.TYPE_INT_RGB
                || binary && !blackWhite((IndexColorModel)colors)
                || cmyk && (!Arrays.equals(colors.getComponentSize(),new int[]{8,8,8,8})
                    || !Arrays.equals(image.getSampleModel().getSampleSize(),new int[]{8,8,8,8}))
                || compression==Compression.JPEG && (binary || cmyk || !(quality>=0 && quality<=1))
                || compression==Compression.CCITT_T6 && !binary)
            throw new IOException("Unsupported raster type, compression or quality");
        state=State.STOPPED;
        if (cmyk) {
            inks(image,top);
        } else {
            var encoding=switch (compression) {
                case NONE -> "95020301";
                case JPEG -> "95028301";
                case CCITT_T6 -> "95028201";
            };
            var descriptor=binary ? "960101" : gray ? "9601089b06001200000008" : AfpRgb.RGB;
            AfpRgb.begin(writer,width,h,dpi,top,encoding+descriptor);
            if (compression==Compression.NONE)
                data(binary ? binary(image) : gray ? plane(image,0) : rgb(image),0);
            else data(IocaCompression.encode(image,compression==Compression.CCITT_T6,quality),0);
        }
        AfpRgb.end(writer);
        row+=h;
        state=State.PAGE;
    }

    private static boolean blackWhite(IndexColorModel colors) {
        return colors.getPixelSize()==1 && colors.getRGB(0)==0xff000000 && colors.getRGB(1)==0xffffffff;
    }

    private byte[] binary(BufferedImage image) {
        int stride=(width+7)/8;
        var packed=new byte[stride*image.getHeight()];
        for (int y=0;y<image.getHeight();y++)
            for (int x=0;x<width;x++)
                if (image.getRaster().getSample(x,y,0)==0) packed[y*stride+x/8]|=(byte)(128>>(x%8));
        return packed;
    }

    private byte[] plane(BufferedImage image,int channel) {
        var bytes=new byte[width*image.getHeight()];
        int[] line=new int[width];
        for (int y=0,p=0;y<image.getHeight();y++) {
            image.getRaster().getSamples(0,y,width,1,channel,line);
            for (int sample:line) bytes[p++]=(byte)sample;
        }
        return bytes;
    }

    // IOCA Reference 6.1, FS45 pp. 116–123. One tile per image at relative
    // resolution 1, with no TOC entries and four uncompressed 8-bit planes.
    private void inks(BufferedImage image,int top) throws IOException {
        int h=image.getHeight();
        AfpRgb.environment(writer,width,h,dpi,top);
        var hex=HexFormat.of();
        byte[] prefix=hex.parseHex("70009101fffebb000200008c00b5080000000000000000b609");
        byte[] fields=hex.parseHex("0195020301960120980504080808089b09000400000008080808");
        var tile=ByteBuffer.allocate(prefix.length+8+fields.length).put(prefix).putInt(width).putInt(h).put(fields);
        field(writer,0xd3eefb,tile.array());
        for (int band=0;band<4;band++) data(plane(image,band),band+1);
        field(writer,0xd3eefb,hex.parseHex("8d00"));
    }

    private byte[] rgb(BufferedImage image) {
        byte[] samples=new byte[width*image.getHeight()*3];
        int[] line=new int[width];
        for (int y=0,p=0;y<image.getHeight();y++) {
            image.getRGB(0,y,width,1,line,0,width);
            for (int pixel:line) {
                samples[p++]=(byte)(pixel>>>16);
                samples[p++]=(byte)(pixel>>>8);
                samples[p++]=(byte)pixel;
            }
        }
        return samples;
    }

    private void data(byte[] bytes,int plane) throws IOException {
        int header=plane==0 ? 4 : 7;
        for (int p=0;p<bytes.length;) {
            int n=Math.min(24000,bytes.length-p);
            var part=ByteBuffer.allocate(header+n);
            part.putShort((short)(plane==0 ? 0xfe92 : 0xfe9c)).putShort((short)(n+header-4));
            if (plane!=0) part.put((byte)plane).putShort((short)0);
            field(writer,0xd3eefb,part.put(bytes,p,n).array());
            p+=n;
        }
    }

    public void endPage() throws IOException {
        require(State.PAGE);
        if (row!=height) throw new IOException("Incomplete AFP raster page");
        state=State.STOPPED;
        field(writer,0xd3a9af);
        pages++;
        state=State.DOCUMENT;
    }

    public void finish() throws IOException {
        require(State.DOCUMENT);
        if (pages==0) throw new IOException("No AFP raster pages");
        state=State.STOPPED;
        field(writer,0xd3a9a8);
    }

    private void require(State expected) throws IOException {
        if (state!=expected) throw new IOException("Invalid AFP raster writer state");
    }
}
