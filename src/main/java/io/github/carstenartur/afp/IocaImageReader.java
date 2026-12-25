package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

/** Strict initial IOCA content reader. Only explicitly supported raw bilevel encoding is accepted. */
public final class IocaImageReader implements IocaParameterReader.Listener {
    private final int maxPixels;
    private final boolean oneIsBlack;
    private IocaImageSize size;
    private IocaImageEncoding encoding;
    private IocaImageContent content;
    private int state;
    public IocaImageReader(int maxPixels,boolean oneIsBlack) {
        this(maxPixels,oneIsBlack,null);
    }
    IocaImageReader(int maxPixels,boolean oneIsBlack,IocaImageSize supplied) {
        size=supplied;
        if(supplied!=null) encoding=new IocaImageEncoding(3,1);
        if(maxPixels<=0) throw new IllegalArgumentException("Invalid pixel limit");
        this.maxPixels=maxPixels; this.oneIsBlack=oneIsBlack;
    }
    @Override public void parameter(int id,byte[] body) throws IOException {
        switch(id) {
            case 0x70 -> {
                if(state!=0 || body.length!=0) throw new IOException("Unexpected begin segment");
                state=3;
            }
            case 0x71 -> {
                if(state!=2 || body.length!=0) throw new IOException("Unexpected end segment");
                state=4;
            }
            case 0x96 -> {
                if(state!=1 || content!=null || body.length!=1 || body[0]!=1) throw new IOException("Unsupported IDE size");
            }
            case 0x91 -> {
                if(state!=3 || body.length!=1 || body[0]!=(byte)0xff) throw new IOException("Unexpected begin image content");
                state=1;
            }
            case 0x94 -> {
                if(state!=1 || size!=null || content!=null) throw new IOException("Unexpected image size");
                size=IocaImageSize.read(body);
            }
            case 0x95 -> {
                if(state!=1 || encoding!=null || content!=null) throw new IOException("Unexpected image encoding");
                encoding=IocaImageEncoding.read(body);
                encoding.requireUncompressedRowAligned();
            }
            case 0xfe92 -> {
                if(state!=1 || size==null || encoding==null) throw new IOException("Missing image descriptors");
                if(content==null) content=new IocaImageContent(size.width(),size.height(),oneIsBlack,maxPixels);
                content.append(body);
            }
            case 0x93 -> {
                if(state!=1 || content==null || body.length!=0) throw new IOException("Unexpected end image content");
                state=2;
            }
            default -> throw new IOException("Unsupported IOCA parameter: "+Integer.toHexString(id));
        }
    }
    public PageModel.Image finish(double x,double y) throws IOException {
        if(state!=4) throw new IOException("Unclosed image segment");
        return finish(new io.github.carstenartur.afp.model.ObjectArea(x,y,size.pointWidth(),size.pointHeight()));
    }
    public PageModel.Image finish(io.github.carstenartur.afp.model.ObjectArea area) throws IOException {
        if(state!=4) throw new IOException("Unclosed image segment");
        return content.finish(area.x(),area.y(),area.width(),area.height());
    }
}
