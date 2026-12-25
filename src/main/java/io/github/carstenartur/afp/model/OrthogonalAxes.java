package io.github.carstenartur.afp.model;

/** Orthogonal axes in a rectangular object with a top-left page-space origin.
 * This geometry helper does not define format-specific origin rules.
 */
public final class OrthogonalAxes {
    private OrthogonalAxes() {}
    public static Transform fromCorner(int inlineMinutes,int baselineMinutes,double width,double height) {
        if (!Double.isFinite(width) || !Double.isFinite(height) || width<=0 || height<=0)
            throw new IllegalArgumentException("Invalid object geometry");
        int[] i = axis(inlineMinutes), b = axis(baselineMinutes);
        if (i[0]*b[0]+i[1]*b[1]!=0) throw new IllegalArgumentException("Axes must be orthogonal");
        return new Transform(i[0],i[1],b[0],b[1],
                i[0]<0 || b[0]<0 ? width : 0,
                i[1]<0 || b[1]<0 ? height : 0);
    }
    private static int[] axis(int angle) {
        return switch(angle) {
            case 0 -> new int[]{1,0};
            case 5400 -> new int[]{0,1};
            case 10800 -> new int[]{-1,0};
            case 16200 -> new int[]{0,-1};
            default -> throw new IllegalArgumentException("Unsupported orthogonal angle");
        };
    }
}
