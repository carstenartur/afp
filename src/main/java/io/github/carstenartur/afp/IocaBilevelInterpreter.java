package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;

/** Strict IOCA image-content subset with externally resolved image geometry and encoding. */
public final class IocaBilevelInterpreter implements IocaParameterReader.Listener {
    private final IocaImageContent content;
    private int state;
    public IocaBilevelInterpreter(int width,int height,boolean oneIsBlack,int maxPixels) throws IOException {
        content=new IocaImageContent(width,height,oneIsBlack,maxPixels);
    }
    @Override public void parameter(int identifier,byte[] body) throws IOException {
        switch(identifier) {
            case 0x91 -> {
                if(state!=0 || body.length!=0) throw new IOException("Unexpected begin image content");
                state=1;
            }
            case 0xfe92 -> {
                if(state!=1) throw new IOException("Image data outside image content");
                content.append(body);
            }
            case 0x93 -> {
                if(state!=1 || body.length!=0) throw new IOException("Unexpected end image content");
                state=2;
            }
            default -> throw new IOException("Unsupported IOCA parameter: "+Integer.toHexString(identifier));
        }
    }
    public PageModel.Image finish(double x,double y,double width,double height) throws IOException {
        if(state!=2) throw new IOException("Unclosed image content");
        return content.finish(x,y,width,height);
    }
}
