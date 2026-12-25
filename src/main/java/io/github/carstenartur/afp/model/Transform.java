package io.github.carstenartur.afp.model;

/** Immutable affine transform in column-vector convention. */
public record Transform(double a, double b, double c, double d, double e, double f) {
    public static final Transform IDENTITY = new Transform(1, 0, 0, 1, 0, 0);
    public Transform {
        for (double v : new double[]{a,b,c,d,e,f}) {
            if (!Double.isFinite(v)) throw new IllegalArgumentException("Non-finite transform");
        }
    }
    /** Clockwise in page coordinates. The pivot stays fixed. */
    public static Transform rotation(double degrees,double x,double y) {
        double radians=Math.toRadians(degrees%360);
        double c=Math.cos(radians), s=Math.sin(radians);
        if (degrees%90==0) { c=Math.rint(c); s=Math.rint(s); }
        return new Transform(c,s,-s,c,x-c*x+s*y,y-s*x-c*y);
    }
    public record Point(double x, double y) {}
    public Point apply(double x, double y) {
        return new Point(a*x+c*y+e, b*x+d*y+f);
    }
    /** Returns this composed with right; right is applied first. */
    public Transform compose(Transform right) {
        return new Transform(a*right.a+c*right.b, b*right.a+d*right.b,
                a*right.c+c*right.d, b*right.c+d*right.d,
                a*right.e+c*right.f+e, b*right.e+d*right.f+f);
    }
}
