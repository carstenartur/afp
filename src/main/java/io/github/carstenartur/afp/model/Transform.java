package io.github.carstenartur.afp.model;

/** Immutable affine transform in column-vector convention. */
public record Transform(double a, double b, double c, double d, double e, double f) {
    public static final Transform IDENTITY = new Transform(1, 0, 0, 1, 0, 0);
    public Transform {
        for (double v : new double[]{a,b,c,d,e,f}) {
            if (!Double.isFinite(v)) throw new IllegalArgumentException("Non-finite transform");
        }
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
