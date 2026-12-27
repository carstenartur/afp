package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;
import io.github.carstenartur.afp.model.ObjectArea;
import io.github.carstenartur.afp.render.PageModel;

/** Include Object, for unrotated IOCA images in the page reference coordinate system. */
record ImageInclude(String name, ObjectArea area, boolean preserveAspect,boolean jpeg) {


    static String name(byte[] bytes) throws IOException {
        if(bytes.length<8) throw new IOException("Missing resource name");
        String name=new String(bytes,0,8,Charset.forName("IBM037")).stripTrailing();
        if(name.isBlank()) throw new IOException("Empty resource name");
        return name;
    }

    static ImageInclude read(byte[] b, PageGeometry page) throws IOException {
        return read(b,page,name(b));
    }

    static ImageInclude read(byte[] b,PageGeometry page,String resource) throws IOException {
        boolean jpeg=b.length>=27 && b[9]==(byte)0x92;
        if(b.length<27 || b[8]!=0 || !jpeg && b[9]!=(byte)0xfb || b[16]!=0 || b[17]!=0
                || b[18]!=0x2d || b[19]!=0 || b[26]!=1)
            throw new IOException("Unsupported image include type, orientation or coordinate system");
        for(int p=20;p<26;p++) if(b[p]!=(jpeg ? 0 : (byte)0xff))
            throw new IOException("Unsupported image content offset");
        byte[] geometry=new byte[b.length-27];
        int used=0, mapping=-1;
        boolean classified=false;
        for(int p=27;p<b.length;) {
            int n=Byte.toUnsignedInt(b[p]);
            if(n<2 || n>b.length-p) throw new IOException("Invalid IOB triplet length");
            int id=Byte.toUnsignedInt(b[p+1]);
            switch(id) {
                case 0x10 -> {
                    if (!jpeg || classified || !JpegResources.descriptor(b,p)) throw new IOException("Invalid JPEG classification");
                    classified=true;
                }
                case 4 -> {
                    if(n!=3 || mapping!=-1) throw new IOException("Invalid image include mapping");
                    mapping=Byte.toUnsignedInt(b[p+2]);
                }
                case 0x4b,0x4c -> {
                    System.arraycopy(b,p,geometry,used,n);
                    used+=n;
                }
                default -> throw new IOException("Unsupported image include triplet");
            }
            p+=n;
        }
        if(jpeg ? !classified || mapping!=0x60 : mapping!=0x20 && mapping!=0x60) throw new IOException("Unsupported image include mapping");
        var descriptor=ObjectAreaDescriptor.read(Arrays.copyOf(geometry,used));
        // Position is relative to the page coordinate system; extent has its own measurement units.
        var area=new ObjectArea(signed24(b,10)*page.inlineScale(),signed24(b,13)*page.baselineScale(),
                720.0*descriptor.width()/descriptor.xUnits(),720.0*descriptor.height()/descriptor.yUnits());
        return new ImageInclude(resource,area,mapping==0x20,jpeg);
    }

    PageModel.Image place(PageModel.Image image) {
        double x=area.x(),y=area.y(),w=area.width(),h=area.height();
        if(preserveAspect) {
            double scale=Math.min(w/image.width(),h/image.height());
            double nw=image.width()*scale,nh=image.height()*scale;
            x+=(w-nw)/2; y+=(h-nh)/2; w=nw; h=nh;
        }
        return new PageModel.Image(x,y,w,h,image.pixelWidth(),image.pixelHeight(),image.argb());
    }

    private static int signed24(byte[] b,int p) {
        return (b[p]<<16) | Byte.toUnsignedInt(b[p+1])<<8 | Byte.toUnsignedInt(b[p+2]);
    }
}
