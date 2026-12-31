// SPDX-License-Identifier: MIT
package io.github.carstenartur.afp;

import static io.github.carstenartur.afp.AfpRgb.field;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.desktop.PrintRaster;
import java.io.*;
import java.nio.*;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.*;

/**
 * Streaming creation of a constrained AFP document. Units are points from the top left.
 * Native text uses IBM500 and the receiving device's default font. For controlled visual
 * output from another Document Core provider use {@link #raster} instead.
 */
public final class AfpComposer {
    private static final Charset EBCDIC=Charset.forName("IBM500");
    private final AfpWriter writer;
    private boolean group,page,finished;
    private int pages,first,width,height;

    private AfpComposer(AfpWriter writer) { this.writer=writer; }
    @FunctionalInterface public interface Content { void compose(AfpComposer job) throws IOException; }

    /** The callback owns this composer only until it returns. Close every page and group explicitly. */
    public static AfpWriter.Receipt create(Path output,String name,Content content) throws IOException {
        return AfpWriter.publish(output,writer -> {
            var job=new AfpComposer(writer);
            field(writer,0xd3a8a8,Arrays.copyOf(name(name),10));
            try {
                content.compose(job);
                if (job.page || job.group || job.pages==0) throw new IOException("Incomplete or empty AFP document");
                field(writer,0xd3a9a8);
            } finally { job.finished=true; }
        },AfpResources::validate);
    }

    /** Turn a synchronous printable source into uncompressed IOCA proof pages with no copied tags. */
    public static AfpWriter.Receipt raster(Path output,String name,DocumentJob.Source source,int dpi) throws IOException {
        return create(output,name,job -> DocumentJob.run(source,new DocumentJob.Target() {
            private long remaining=AfpRgb.MAX_PIXELS;
            @Override public DocumentJob.Capabilities capabilities() {
                return new DocumentJob.Capabilities(true,true,true,true,true);
            }
            @Override public void accept(io.github.carstenartur.document.Page current) throws IOException {
                int w=PrintRaster.pixels(current.width(),dpi),h=PrintRaster.pixels(current.height(),dpi);
                if ((remaining-=(long)w*h)<0) throw new IOException("AFP RGB job limit");
                job.start(AfpRgb.geometry(w,h,dpi),false);
                AfpRgb.image(job.writer,current,dpi,List.of());
                job.endPage();
            }
        },DocumentJob.Limits.DEFAULT));
    }

    public AfpComposer beginGroup(String label) throws IOException {
        require(!group && !page);
        field(writer,0xd3a8ad,name(label));
        group=true;
        first=pages;
        return this;
    }

    /** Local TLE in the outer group, before its first page (AFPC-0004-10, pp. 342–343). */
    public AfpComposer tag(String key,String value) throws IOException {
        require(group && !page && pages==first);
        var k=encoded(key,250);
        var v=encoded(value,250);
        var tag=ByteBuffer.allocate(8+k.length+v.length);
        tag.put((byte)(k.length+4)).put((byte)2).putShort((short)0x0b00).put(k);
        tag.put((byte)(v.length+4)).put((byte)0x36).putShort((short)0).put(v);
        field(writer,0xd3a090,tag.array());
        return this;
    }

    public AfpComposer endGroup() throws IOException {
        require(group && !page && pages>first);
        field(writer,0xd3a9ad);
        group=false;
        return this;
    }

    // One tenth of a point per unit. Match the PGD and PTD measurement bases.
    public AfpComposer page(double widthPt,double heightPt) throws IOException {
        require(!page);
        width=units(widthPt,1,32767);
        height=units(heightPt,1,32767);
        start(ByteBuffer.allocate(15).putShort((short)0).putShort((short)7200).putShort((short)7200)
                .put((byte)0).putShort((short)width).put((byte)0).putShort((short)height).array(),true);
        return this;
    }

    private void start(byte[] pgd,boolean nativeText) throws IOException {
        require(!page && pages<100_000);
        field(writer,0xd3a8af);
        field(writer,0xd3a8c9);
        field(writer,0xd3a6af,pgd);
        if (nativeText) field(writer,0xd3b19b,Arrays.copyOf(pgd,14));
        field(writer,0xd3a9c9);
        page=true;
        pages++;
    }

    /** One explicit PTOCA TRN, up to 253 bytes. No wrapping or clipping adjustment. */
    public AfpComposer text(double x,double baseline,String value) throws IOException {
        byte[] bytes=encoded(value,253);
        var ptx=position(x,baseline,bytes.length+2);
        ptx.put((byte)(bytes.length+2)).put((byte)0xda).put(bytes);
        return paint(ptx);
    }

    public AfpComposer rule(double x,double y,double length,double thickness) throws IOException {
        var ptx=position(x,y,7);
        ptx.put((byte)7).put((byte)0xe4).putShort((short)units(length,1,width-units(x,0,width-1)))
                .putShort((short)units(thickness,1,height-units(y,0,height-1))).put((byte)0);
        return paint(ptx);
    }

    private ByteBuffer position(double x,double y,int size) throws IOException {
        require(page);
        return ByteBuffer.allocate(10+size).putShort((short)0x2bd3)
                .putShort((short)0x04c7).putShort((short)units(x,0,width-1))
                .putShort((short)0x04d3).putShort((short)units(y,0,height-1));
    }

    private AfpComposer paint(ByteBuffer ptx) throws IOException {
        field(writer,0xd3a89b);
        field(writer,0xd3ee9b,ptx.array());
        field(writer,0xd3a99b);
        return this;
    }

    public AfpComposer endPage() throws IOException {
        require(page);
        field(writer,0xd3a9af);
        page=false;
        return this;
    }

    private void require(boolean valid) throws IOException {
        if (finished || !valid) throw new IOException("Invalid AFP composer state or page limit");
    }

    private static int units(double pt,int min,int max) throws IOException {
        long value=Math.round(pt*10);
        if (!Double.isFinite(pt) || pt<0 || value<min || value>max) throw new IOException("Coordinate out of range");
        return (int)value;
    }

    private static byte[] name(String label) throws IOException {
        if (label.isBlank()) throw new IOException("Blank AFP name");
        byte[] name=encoded(label,8);
        var result=Arrays.copyOf(name,8);
        Arrays.fill(result,name.length,8,(byte)0x40);
        return result;
    }

    private static byte[] encoded(String text,int max) throws IOException {
        if (text.isEmpty() || text.length()>max || text.chars().anyMatch(Character::isISOControl))
            throw new IOException("Invalid IBM500 text length or control character");
        var data=EBCDIC.newEncoder().encode(CharBuffer.wrap(text));
        var result=new byte[data.remaining()];
        data.get(result);
        return result;
    }
}
