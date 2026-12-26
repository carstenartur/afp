package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.io.Writer;
import java.util.Objects;

/** Writes one standalone SVG document per render call to a caller-owned writer. */
public final class SvgWriter implements PageRenderer {
    @FunctionalInterface
    public interface PngEncoder {
        byte[] encode(PageModel.Image image) throws IOException;
    }
    private final PngEncoder png;
    private final Writer output;
    private final java.util.function.Function<PageModel.Positioned,String> labels;
    private boolean written;
    private int clipId,patternId;

    public SvgWriter(Writer output, PngEncoder png) {
        this(output,png,mark->"");
    }

    public SvgWriter(Writer output,PngEncoder png,java.util.function.Function<PageModel.Positioned,String> labels) {
        this.labels=Objects.requireNonNull(labels);
        this.png = Objects.requireNonNull(png);
        this.output = Objects.requireNonNull(output);
    }

    @Override public void render(PageModel page) throws IOException {
        if (written) throw new IOException("SVG backend accepts one page per writer");
        written = true;
        output.write("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + page.width()
                + "pt\" height=\"" + page.height() + "pt\" viewBox=\"0 0 "
                + page.width() + " " + page.height() + "\">\n");
        for (var mark : page.marks()) writeMark(mark);
        output.write("</svg>\n");
    }

    private static String strokeAttributes(PageModel.Path path) {
        var style = path.stroke();
        if (path.strokeArgb()==null || style.equals(PageModel.Stroke.DEFAULT)) return "";
        String cap = switch (style.cap()) {
            case BUTT -> "butt";
            case SQUARE -> "square";
            case ROUND -> "round";
        };
        String join = switch (style.join()) {
            case MITER -> "miter";
            case BEVEL -> "bevel";
            case ROUND -> "round";
        };
        var attrs = new StringBuilder(" stroke-linecap=\"").append(cap)
                .append("\" stroke-linejoin=\"").append(join).append('"');
        if (!style.dash().isEmpty()) {
            attrs.append(" stroke-dasharray=\"");
            for (int i=0;i<style.dash().size();i++) {
                if (i>0) attrs.append(' ');
                attrs.append(style.dash().get(i));
            }
            attrs.append('"');
        }
        return attrs.toString();
    }

    private String fill(PageModel.Path path) throws IOException {
        if (path.fillStyle() instanceof PageModel.Gradient g) {
            String id="tile"+(++patternId);
            String element=g.radial() ? "radialGradient" : "linearGradient";
            String coords=g.radial() ? " cx='0' cy='0' r='1'" : " x1='0' y1='0' x2='1' y2='0'";
            String spread=switch (g.spread()) {
                case PAD -> "pad";
                case REFLECT -> "reflect";
                case REPEAT -> "repeat";
            };
            output.write("<defs><"+element+" id='"+id+"' gradientUnits='userSpaceOnUse'"+coords+
                    " spreadMethod='"+spread+"' gradientTransform='"+matrix(g.transform())+"'>");
            for (var stop : g.stops())
                output.write("<stop offset='"+stop.offset()+"' stop-color='"+color(stop.argb())+"'/>");
            output.write("</"+element+"></defs>");
            return " fill='url(#"+id+")'";
        }
        var tile=(PageModel.Image)path.fillStyle();
        if (tile==null) return paint("fill",path.fillArgb());
        String id="tile"+(++patternId);
        output.write("<defs><pattern id=\""+id+"\" patternUnits=\"userSpaceOnUse\" x=\""+tile.x()
                +"\" y=\""+tile.y()+"\" width=\""+tile.width()+"\" height=\""+tile.height()
                +"\" viewBox=\"0 0 "+tile.pixelWidth()+" "+tile.pixelHeight()+"\" preserveAspectRatio=\"none\">"
                +"<image width=\""+tile.pixelWidth()+"\" height=\""+tile.pixelHeight()
                +"\" image-rendering=\"pixelated\" href=\"data:image/png;base64,"
                +java.util.Base64.getEncoder().encodeToString(png.encode(tile))+"\"/></pattern></defs>");
        return " fill=\"url(#"+id+")\"";
    }

    private void writeMark(PageModel.Mark mark) throws IOException {
            switch (mark) {
                case PageModel.Text text -> output.write("<text x=\"" + text.x()
                        + "\" y=\"" + text.y() + "\" font-family=\"" + escape(text.fontFamily())
                        + "\" font-size=\"" + text.size() + "\" fill=\"" + color(text.argb())
                        + "\" fill-opacity=\"" + opacity(text.argb()) + "\""
                        + (text.nominalSpacing() ? " style=\"font-kerning:none;font-variant-ligatures:none\"" : "") + ">"
                        + escape(text.value()) + "</text>\n");
                case PageModel.Path path -> {
                    var d = pathData(path.segments());
                    output.write("<path d=\"" + d + "\"" + (path.evenOdd() ? " fill-rule=\"evenodd\"" : "") + fill(path)
                            + paint("stroke", path.strokeArgb()) + " stroke-width=\""
                            + path.strokeWidth() + "\"" + strokeAttributes(path) + "/>\n");
                }
                case PageModel.Jpeg jpeg -> output.write("<image width='"+jpeg.width()+"' height='"
                        +jpeg.height()+"' preserveAspectRatio='none' href='data:image/jpeg;base64,"
                        +java.util.Base64.getEncoder().encodeToString(jpeg.bytes())+"'/>");
                case PageModel.Image image -> {
                    if (image.vector()!=null) {
                        writeVector(image);
                        break;
                    }
                    output.write("<image x=\"" + image.x() + "\" y=\"" + image.y()
                            + "\" width=\"" + image.width() + "\" height=\"" + image.height()
                            + "\" preserveAspectRatio=\"none\" href=\"data:image/png;base64,"
                            + java.util.Base64.getEncoder().encodeToString(png.encode(image)) + "\"/>\n");
                }
                case PageModel.Positioned positioned -> {
                    for (var clip : positioned.state().clips()) {
                        String id = "clip" + (++clipId);
                        output.write("<defs><clipPath id=\"" + id + "\" clipPathUnits=\"userSpaceOnUse\"><path d=\""
                                + pathData(clip.segments()) + "\" transform=\"" + matrix(clip.transform())
                                + "\"/></clipPath></defs><g clip-path=\"url(#" + id + ")\">\n");
                    }
                    String label=labels.apply(positioned);
                    String attributes=label==null || label.isEmpty()?"":" role=\"img\" aria-label=\""+escape(label)+"\"";
                    output.write("<g"+attributes+" transform=\"" + matrix(positioned.state().transform()) + "\">\n");
                    writeMark(positioned.mark());
                    output.write("</g>\n");
                    for (var clip : positioned.state().clips()) output.write("</g>\n");
                }
                case PageModel.Line line -> output.write("<line x1=\"" + line.x1()
                        + "\" y1=\"" + line.y1() + "\" x2=\"" + line.x2()
                        + "\" y2=\"" + line.y2() + "\" stroke-width=\"" + line.width()
                        + "\" stroke=\"" + color(line.argb()) + "\" stroke-opacity=\""
                        + opacity(line.argb()) + "\"/>\n");
            }
    }

    private void writeVector(PageModel.Image image) throws IOException {
        var vector=image.vector();
        boolean swap=vector.rotation()%180!=0;
        double w=swap?image.height():image.width(),h=swap?image.width():image.height();
        double cx=image.x()+image.width()/2,cy=image.y()+image.height()/2;
        String data=java.util.Base64.getEncoder().encodeToString(vector.svg().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        output.write("<image transform=\"translate("+cx+" "+cy+") rotate("+vector.rotation()+")\" x=\""+(-w/2)
                +"\" y=\""+(-h/2)+"\" width=\""+w+"\" height=\""+h
                +"\" preserveAspectRatio=\"none\" href=\"data:image/svg+xml;base64,"+data+"\"/>\n");
    }

    private static String matrix(io.github.carstenartur.afp.model.Transform t) {
        return "matrix(" + t.a() + " " + t.b() + " " + t.c() + " " + t.d() + " " + t.e() + " " + t.f() + ")";
    }
    private static String pathData(java.util.List<PageModel.Segment> segments) {
                    var d = new StringBuilder();
                    for (var segment : segments) {
                        switch (segment) {
                            case PageModel.Move m -> d.append("M ").append(m.x()).append(' ').append(m.y());
                            case PageModel.To t -> d.append("L ").append(t.x()).append(' ').append(t.y());
                            case PageModel.Quad q -> d.append("Q ").append(q.cx()).append(' ').append(q.cy()).append(' ').append(q.x()).append(' ').append(q.y());
                            case PageModel.Cubic c -> d.append("C ").append(c.cx1()).append(' ').append(c.cy1()).append(' ').append(c.cx2()).append(' ').append(c.cy2()).append(' ').append(c.x()).append(' ').append(c.y());
                            case PageModel.Close ignored -> d.append("Z");
                        }
                        d.append(' ');
                    }

        return d.toString();
    }

    private static String paint(String name, Integer argb) {
        return argb == null ? " " + name + "=\"none\"" : " " + name + "=\"" + color(argb)
                + "\" " + name + "-opacity=\"" + opacity(argb) + "\"";
    }

    private static String color(int argb) {
        return "#" + Integer.toHexString(0x1000000 | (argb & 0xffffff)).substring(1);
    }

    private static double opacity(int argb) { return (argb >>> 24) / 255.0; }

    private static String escape(String text) throws IOException {
        for (int offset = 0; offset < text.length();) {
            int cp = text.codePointAt(offset);
            offset += Character.charCount(cp);
            if (!(cp == 9 || cp == 10 || cp == 13 || cp >= 32 && cp <= 0xd7ff
                    || cp >= 0xe000 && cp <= 0xfffd || cp >= 0x10000 && cp <= 0x10ffff)) {
                throw new IOException("Invalid XML character");
            }
        }
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;")
                .replace("\r", "&#13;").replace("\n", "&#10;").replace("\t", "&#9;");
    }
}
