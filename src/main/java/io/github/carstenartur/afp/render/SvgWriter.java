package io.github.carstenartur.afp.render;

import io.github.carstenartur.document.MemoryBudget;
import java.io.IOException;
import java.io.Writer;
import java.util.Objects;

/** Writes one standalone SVG document per render call to a caller-owned writer. */
public final class SvgWriter implements PageRenderer {
    @FunctionalInterface
    public interface PngEncoder {
        byte[] encode(PageModel.Image image) throws IOException;
    }
    /** Reuse base64 data across sequential pages. Bound both retained text and entry count. */
    public static final class JpegCache implements AutoCloseable {
        private final MemoryBudget.Lease retained;
        private final java.util.IdentityHashMap<PageModel.Jpeg,String> encoded=new java.util.IdentityHashMap<>();
        private int chars;
        private final java.util.IdentityHashMap<PageModel.Jpeg,Integer> slots=new java.util.IdentityHashMap<>();
        private final java.util.function.Consumer<byte[]> receiver;
        private int sharedBytes;

        public JpegCache() { this(new MemoryBudget(16_000_000),null); }

        /**
         * Worker transport only. Emit a numeric data-afp-photo slot instead of an href
         * for each registered JPEG. The consumer must resolve slots before display.
         * Slots stay valid for the document lifetime and are never reassigned.
         */
        public JpegCache(java.util.function.Consumer<byte[]> receiver) {
            this(new MemoryBudget(24_000_000),Objects.requireNonNull(receiver));
        }

        public JpegCache(MemoryBudget budget, java.util.function.Consumer<byte[]> receiver) {
            retained=budget.lease();
            this.receiver=receiver;
        }

        @Override public void close() {
            slots.clear();
            encoded.clear();
            retained.close();
        }

        private Integer share(PageModel.Jpeg jpeg) {
            if (receiver==null) return null;
            Integer slot=slots.get(jpeg);
            if (slot==null && slots.size()<256 && jpeg.byteCount()<=8_000_000-sharedBytes
                    && retained.resize(2L*chars+sharedBytes+jpeg.byteCount())) {
                slot=slots.size();
                try { receiver.accept(jpeg.bytes()); }
                catch(RuntimeException | Error failure) {
                    retained.require(2L*chars+sharedBytes);
                    throw failure;
                }
                slots.put(jpeg,slot);
                sharedBytes+=jpeg.byteCount();
            }
            return slot;
        }

        private String get(PageModel.Jpeg jpeg) {
            String data=encoded.get(jpeg);
            if (data!=null) return data;
            data=java.util.Base64.getEncoder().encodeToString(jpeg.bytes());
            if (data.length()<=8_000_000) {
                if (chars+data.length()>8_000_000 || encoded.size()>=256) {
                    encoded.clear();
                    chars=0;
                    retained.require(sharedBytes);
                }
                if(retained.resize(sharedBytes+2L*(chars+data.length()))) {
                    encoded.put(jpeg,data);
                    chars+=data.length();
                }
            }
            return data;
        }
    }

    /** Bounded per-document cache for repeated immutable glyph outlines. */
    public static final class OutlineCache implements AutoCloseable {
        private final MemoryBudget.Lease retained;
        public OutlineCache(){this(new MemoryBudget(4_000_000));}
        public OutlineCache(MemoryBudget budget){retained=budget.lease();}
        @Override public void close(){paths.clear();retained.close();}
        private final java.util.IdentityHashMap<PageModel.Path,String> paths=new java.util.IdentityHashMap<>();
        private int chars;

        private String get(PageModel.Path path) {
            String result=paths.get(path);
            if (result==null) {
                result=pathData(path.segments());
                if (paths.size()<2048 && result.length()<=2_000_000-chars
                        && retained.resize(2L*(chars+result.length()))) {
                    chars+=result.length();
                    paths.put(path,result);
                }
            }
            return result;
        }
    }

    private final OutlineCache outlines;
    private final JpegCache photos;
    private final PngEncoder png;
    private final Writer output;
    private final java.util.function.Function<PageModel.Positioned,String> labels;
    private boolean written;
    private int clipId,patternId;
    private final java.util.IdentityHashMap<PageModel.Path,String> reusable=new java.util.IdentityHashMap<>();

    private void definePaths(PageModel page) throws IOException {
        if (page.marks().size()<64) return;
        // Share only repeated immutable geometry, never just equal glyph IDs or labels.
        var seen=new java.util.IdentityHashMap<PageModel.Path,Boolean>();
        for (var mark:page.marks()) {
            if (mark instanceof PageModel.Positioned p && p.state().clips().isEmpty()
                    && p.mark() instanceof PageModel.Path path && path.fillStyle()==null
                    && seen.put(path,Boolean.TRUE)!=null && !reusable.containsKey(path)) {
                if (reusable.isEmpty()) output.write("<defs>");
                String id="glyph"+(reusable.size()+1);
                reusable.put(path,id);
                pathElement(path," id=\""+id+"\"");
            }
        }
        if (!reusable.isEmpty()) output.write("</defs>");
    }

    private void pathElement(PageModel.Path path,String id) throws IOException {
        String attrs=fill(path);
        String geometry=id.isEmpty() || outlines==null ? pathData(path.segments()) : outlines.get(path);
        output.write("<path"+id+" d=\""+geometry+"\"" + (path.evenOdd() ? " fill-rule=\"evenodd\"" : "") + attrs
                + paint("stroke", path.strokeArgb()) + " stroke-width=\""
                + path.strokeWidth() + "\"" + strokeAttributes(path) + "/>\n");
    }

    public SvgWriter(Writer output, PngEncoder png) {
        this(output,png,mark->"");
    }

    public SvgWriter(Writer output,PngEncoder png,java.util.function.Function<PageModel.Positioned,String> labels) {
        this(output,png,labels,new JpegCache());
    }

    public SvgWriter(Writer output,PngEncoder png,java.util.function.Function<PageModel.Positioned,String> labels,
                     JpegCache photos) {
        this(output,png,labels,photos,null);
    }

    public SvgWriter(Writer output,PngEncoder png,java.util.function.Function<PageModel.Positioned,String> labels,
                     JpegCache photos,OutlineCache outlines) {
        this.outlines=outlines;
        this.photos=Objects.requireNonNull(photos);
        this.labels=Objects.requireNonNull(labels);
        this.png = Objects.requireNonNull(png);
        this.output = Objects.requireNonNull(output);
    }

    @Override public void render(PageModel page) throws IOException {
        render(page,java.util.Map.of());
    }

    /** Optional source labels keyed by the first mark of each contiguous range. */
    public void render(PageModel page,java.util.Map<Integer,String> sources) throws IOException {
        if (written) throw new IOException("SVG backend accepts one page per writer");
        written = true;
        output.write("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" + page.width()
                + "pt\" height=\"" + page.height() + "pt\" viewBox=\"0 0 "
                + page.width() + " " + page.height() + "\">\n");
        definePaths(page);
        boolean group=false;
        int index=0;
        for (var mark : page.marks()) {
            String source=sources.isEmpty()?null:sources.get(index++);
            if (source!=null) {
                if (group) output.write("</g>");
                output.write("<g data-afp-source=\""+escape(source)+"\">");
                group=true;
            }
            writeMark(mark);
        }
        if (group) output.write("</g>");
        reusable.clear();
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
                +"\" image-rendering=\"pixelated\" href=\"data:image/png;base64,");
        writePng(tile);
        output.write("\"/></pattern></defs>");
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
                case PageModel.Path path -> pathElement(path,"");
                case PageModel.Jpeg jpeg -> {
                    output.write("<image width='"+jpeg.width()+"' height='"
                            +jpeg.height()+"' preserveAspectRatio='none'");
                    var slot=photos.share(jpeg);
                    if (slot!=null) output.write(" data-afp-photo='"+slot);
                    else {
                        output.write(" href='data:image/jpeg;base64,");
                        output.write(photos.get(jpeg));
                    }
                    output.write("'/>");
                }
                case PageModel.Image image -> {
                    if (image.vector()!=null) {
                        writeVector(image);
                        break;
                    }
                    output.write("<image x=\"" + image.x() + "\" y=\"" + image.y()
                            + "\" width=\"" + image.width() + "\" height=\"" + image.height()
                            + "\" preserveAspectRatio=\"none\" href=\"data:image/png;base64,");
                    writePng(image);
                    output.write("\"/>\n");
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
                    if (positioned.state().clips().isEmpty() && positioned.mark() instanceof PageModel.Path path
                            && reusable.containsKey(path)) {
                        output.write("<use href=\"#"+reusable.get(path)+"\""+attributes+" transform=\""
                                +placement(positioned.state().transform())+"\"/>");
                        break;
                    }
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

    // Keep only a fixed-size Base64 block alongside the PNG, even on TeaVM.
    private void writePng(PageModel.Image image) throws IOException {
        byte[] data=png.encode(image);
        final String alphabet="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        if (data.length<=12288) {
            output.write(java.util.Base64.getEncoder().encodeToString(data));
            return;
        }
        // TeaVM does not provide Base64.Encoder.encode(byte[],byte[]).
        char[] chars=new char[16384];
        int used=0, pos=0;
        while (pos<=data.length-3) {
            int bits=(data[pos]&255)<<16 | (data[pos+1]&255)<<8 | data[pos+2]&255;
            pos+=3;
            chars[used++]=alphabet.charAt(bits>>>18);
            chars[used++]=alphabet.charAt(bits>>>12&63);
            chars[used++]=alphabet.charAt(bits>>>6&63);
            chars[used++]=alphabet.charAt(bits&63);
            if (used==chars.length) {
                output.write(chars,0,used);
                used=0;
            }
        }
        if (used>0) output.write(chars,0,used);
        if (pos<data.length) output.write(java.util.Base64.getEncoder()
                .encodeToString(java.util.Arrays.copyOfRange(data,pos,data.length)));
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

    private static String placement(io.github.carstenartur.afp.model.Transform t) {
        if (t.a()==1 && t.b()==0 && t.c()==0 && t.d()==1)
            return "translate("+t.e()+" "+t.f()+")";
        return matrix(t);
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
