package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.model.ObjectArea;

/** Adapter for externally supplied raster dimensions; shares the IOCA segment parser. */
public final class IocaBilevelInterpreter implements IocaParameterReader.Listener {
    private final IocaImageReader reader;
    public IocaBilevelInterpreter(int width,int height,boolean oneIsBlack,int maxPixels) throws IOException {
        reader=new IocaImageReader(maxPixels,oneIsBlack,new IocaImageSize(720,720,width,height));
    }
    @Override public void parameter(int identifier,byte[] body) throws IOException {
        reader.parameter(identifier,body);
    }
    public PageModel.Image finish(double x,double y,double width,double height) throws IOException {
        return reader.finish(new ObjectArea(x,y,width,height));
    }
}
