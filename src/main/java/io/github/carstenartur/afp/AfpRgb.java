// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.desktop.PageComparison.Box;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Uncompressed RGB IOCA output. One image per horizontal band, in page coordinates. */
final class AfpRgb {
    private AfpRgb() {}
    static final int MAX_PIXELS=20_000_000;
    private static final HexFormat HEX=HexFormat.of();

    static final String RGB="9601189b080001000000080808";

    static byte[] geometry(int width,int height,int dpi) {
        if (width<1 || height<1 || width>16384 || height>16384 || dpi<1 || dpi>1200)
            throw new IllegalArgumentException("Invalid raster page");
        short units=(short)(dpi*10);
        return ByteBuffer.allocate(15).putShort((short)0).putShort(units).putShort(units)
                .put((byte)0).putShort((short)width).put((byte)0).putShort((short)height).array();
    }

    static void image(AfpWriter writer,Page page,int dpi,List<Box> masks) throws IOException {
        image(writer,page,dpi,List.copyOf(masks),new PrintRaster.Session(),AfpGroups.sha256());
    }

    static void image(AfpWriter writer,Page page,int dpi,List<Box> masks,
                      PrintRaster.Session raster,MessageDigest digest) throws IOException {
        int w=PrintRaster.pixels(page.width(),dpi), h=PrintRaster.pixels(page.height(),dpi);
        if ((long)w*h>MAX_PIXELS || masks.size()>32) throw new IOException("RGB page limit");
        for (var box:masks) {
            if (box.x()>w-box.width() || box.y()>h-box.height()) throw new IOException("Mask outside raster");
        }
        byte[] line=new byte[3*w];
        var block=ByteBuffer.allocate(24004);
        raster.read(page,w,h,Math.min(h,128),(top,rows,pixels)->{
            begin(writer,w,rows,dpi,top,"95020301"+RGB);
            block.clear().position(4);
            for (int y=0;y<rows;y++) {
                for (int x=0, p=0;x<w;x++) {
                    int color=pixels[y*w+x];
                    line[p++]=(byte)(color>>>16);
                    line[p++]=(byte)(color>>>8);
                    line[p++]=(byte)color;
                }
                // Remove the samples before they enter the IOCA stream, including at strip boundaries.
                for (var box:masks) {
                    if (top+y>=box.y() && top+y-box.y()<box.height())
                        Arrays.fill(line,3*box.x(),3*(box.x()+box.width()),(byte)0);
                }
                digest.update(line);
                for (int p=0;p<line.length;) {
                    int n=Math.min(block.remaining(),line.length-p);
                    block.put(line,p,n);
                    p+=n;
                    if (!block.hasRemaining()) flush(writer,block);
                }
            }
            if (block.position()>4) flush(writer,block);
            end(writer);
        });
    }

    // A block contains whole RGB triples. Never emit stale bytes from a preceding band.
    private static void flush(AfpWriter writer,ByteBuffer block) throws IOException {
        int n=block.position();
        block.putShort(0,(short)0xfe92).putShort(2,(short)(n-4));
        field(writer,0xd3eefb,n==block.capacity() ? block.array() : Arrays.copyOf(block.array(),n));
        block.position(4);
    }

    // MO:DCA AFPC-0004-10, Fig. 45. Explicit OBD, OBP and IDD, 24-bit RGB as in the gallery.
    static byte[] environment(AfpWriter writer,int width,int height,int dpi,int top) throws IOException {
        short units=(short)(10*dpi), w=(short)width, h=(short)height;
        byte[] size=ByteBuffer.allocate(9).put((byte)0).putShort(units).putShort(units).putShort(w).putShort(h).array();
        byte[] area=ByteBuffer.allocate(20).put(HEX.parseHex("034301084b0000")).putShort(units).putShort(units)
                .put(HEX.parseHex("094c02")).put((byte)0).putShort(w).put((byte)0).putShort(h).array();
        byte[] position=HEX.parseHex("011700000000000000002d000000000000000000002d0001");
        ByteBuffer.wrap(position).putShort(6,(short)top);
        field(writer,0xd3a8fb);
        field(writer,0xd3a8c7);
        field(writer,0xd3a66b,area);
        field(writer,0xd3ac6b,position);
        field(writer,0xd3a6fb,size);
        field(writer,0xd3a9c7);
        return size;
    }

    static void begin(AfpWriter writer,int width,int height,int dpi,int top,String hex) throws IOException {
        byte[] size=environment(writer,width,height,dpi,top);
        byte[] start=HEX.parseHex("70009101ff9409");
        byte[] descriptor=HEX.parseHex(hex);
        field(writer,0xd3eefb,ByteBuffer.allocate(start.length+size.length+descriptor.length)
                .put(start).put(size).put(descriptor).array());
    }

    static void end(AfpWriter writer) throws IOException {
        field(writer,0xd3eefb,HEX.parseHex("93007100"));
        field(writer,0xd3a9fb);
    }

    static void field(AfpWriter writer,int id,byte... body) throws IOException {
        writer.write(new StructuredField(id,0,0,body));
    }
}
