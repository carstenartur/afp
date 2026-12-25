package io.github.carstenartur.afp.model;

/** Resolved object area in page-space points, independent of source raster resolution. */
public record ObjectArea(double x,double y,double width,double height) {
    public ObjectArea {
        if(!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(width)
                || !Double.isFinite(height) || width<=0 || height<=0)
            throw new IllegalArgumentException("Invalid object area");
    }
    public static ObjectArea fromUnits(int x,int y,int width,int height,int xUnits,int yUnits) {
        if(xUnits<=0 || yUnits<=0) throw new IllegalArgumentException("Invalid object area units");
        return new ObjectArea(720.0*x/xUnits,720.0*y/yUnits,720.0*width/xUnits,720.0*height/yUnits);
    }
}
