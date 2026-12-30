package io.github.carstenartur.document.pdf;

import static io.github.carstenartur.document.pdf.PdfDocument.num;

import io.github.carstenartur.document.Page;
import io.github.carstenartur.document.Page.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;

final class PdfCanvas implements Page.Canvas, Page.Pen {
    private final PdfDocument doc;
    private final StringBuilder code = new StringBuilder();
    private final LinkedHashSet<Integer> images = new LinkedHashSet<>();
    private final LinkedHashSet<Integer> shades = new LinkedHashSet<>();
    private int font, depth;
    private double minX = Double.POSITIVE_INFINITY, minY = minX, maxX = -minX, maxY = -minX;

    private void include(double x, double y) {
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
    }

    String bounds() {
        return "["
                + num(minX - 1)
                + " "
                + num(minY - 1)
                + " "
                + num(maxX + 1)
                + " "
                + num(maxY + 1)
                + "]";
    }

    @Override
    public void symbol(Object key, int cost, Shape shape, boolean evenOdd, int fill)
            throws IOException {
        int id = doc.symbol(key, cost, shape, evenOdd, fill);
        if (id == 0) Page.Canvas.super.symbol(key, cost, shape, evenOdd, fill);
        else {
            images.add(id);
            op("/I" + id + " Do");
        }
    }

    PdfCanvas(PdfDocument doc) {
        this.doc = doc;
    }

    private void op(String op, double... values) {
        for (double v : values) code.append(num(v)).append(' ');
        code.append(op).append('\n');
        if (code.length() > 16777216) throw new IllegalArgumentException("PDF page content limit");
    }

    @Override
    public void save() {
        if (++depth > 28) throw new IllegalArgumentException("Graphics stack limit");
        op("q");
    }

    @Override
    public void restore() {
        if (--depth < 0) throw new IllegalArgumentException("Graphics stack underflow");
        op("Q");
    }

    @Override
    public void transform(double a, double b, double c, double d, double e, double f) {
        op("cm", a, b, c, d, e, f);
    }

    @Override
    public void move(double x, double y) {
        include(x, y);
        op("m", x, y);
    }

    @Override
    public void line(double x, double y) {
        include(x, y);
        op("l", x, y);
    }

    @Override
    public void curve(double a, double b, double c, double d, double x, double y) {
        include(a, b);
        include(c, d);
        include(x, y);
        op("c", a, b, c, d, x, y);
    }

    @Override
    public void close() {
        op("h");
    }

    @Override
    public void clip(Shape shape, boolean evenOdd) {
        shape.trace(this);
        op(evenOdd ? "W* n" : "W n");
    }

    private void paint(String op, int color) {
        if ((color >>> 24) != 255)
            throw new IllegalArgumentException("Translucent vector paint unsupported");
        if (doc.press == null) {
            op(op, ((color >> 16) & 255) / 255., ((color >> 8) & 255) / 255., (color & 255) / 255.);
        } else {
            int ink = doc.press.colors.convert(color);
            op(op.equals("rg") ? "k" : "K", (ink >>> 24) / 255., ((ink >>> 16) & 255) / 255.,
                    ((ink >>> 8) & 255) / 255., (ink & 255) / 255.);
        }
    }

    @Override
    public void path(Shape shape, boolean evenOdd, Integer fill, Integer ink, Stroke stroke) {
        if (fill != null) paint("rg", fill);
        if (ink != null) {
            paint("RG", ink);
            op("w", stroke.width());
            op("J", stroke.cap());
            op("j", stroke.join());
            op("M", stroke.miter());
            code.append('[');
            for (double d : stroke.dash()) code.append(num(d)).append(' ');
            code.append("] ");
            op("d", stroke.phase());
        }
        shape.trace(this);
        op(fill == null ? "S" : (ink == null ? "f" : "B") + (evenOdd ? "*" : ""));
    }

    @Override
    public void text(String family, String text, double size, double x, double y, int color)
            throws IOException {
        if (text.isEmpty()) return;
        if (family.startsWith("AFPEmbedded") || family.startsWith("Vertical"))
            throw new IOException("Unresolved embedded font");
        font = doc.fontId();
        paint("rg", color);
        code.append("BT /F ");
        op("Tf", size);
        op("Tm", 1, 0, 0, -1, x, y);
        // A PDF 1.6 string holds at most 32767 bytes. Preserve the running text position.
        String encoded = doc.encode(text);
        int part = 16383 * 4;
        for (int i = 0; i < encoded.length(); ) {
            int end = i + Math.min(encoded.length() - i, part);
            code.append('<').append(encoded,i,end).append("> Tj ");
            i = end;
        }
        code.append("ET\n");
    }

    private void image(int id, int w, int h) {
        images.add(id);
        save();
        transform(w, 0, 0, -h, 0, h);
        op("/I" + id + " Do");
        restore();
    }

    @Override
    public void jpeg(Object key, int w, int h, java.util.function.Supplier<byte[]> source)
            throws IOException {
        image(doc.photo(key, w, h, source), w, h);
    }

    @Override
    public void pixels(int w, int h, int[] argb) throws IOException {
        pixels(w,h,argb,false);
    }

    @Override public void shade(Page.Gradient gradient) throws IOException {
        int id=doc.reserve();
        String space = doc.press == null ? "/DeviceRGB" : doc.press.gradientSpace(doc);
        doc.object(id, PdfShading.gradient(gradient, space));
        shades.add(id);
        op("/Sh"+id+" sh");
    }

    @Override public void pixels(int w,int h,int[] argb,boolean interpolate) throws IOException {
        if (interpolate && doc.archival) throw new IOException("PDF/A requires interpolation off");
        if (w < 1 || h < 1 || (long) w * h != argb.length || argb.length > 16000000)
            throw new IOException("Invalid PDF raster");
        String dict =
                "/Type /XObject /Subtype /Image /Width "
                        + w
                        + " /Height "
                        + h
                        + (interpolate ? " /Interpolate true" : "")
                        + " /BitsPerComponent 8 /ColorSpace ";
        String mask = "";
        for (int p : argb) {
            if ((p >>> 24) == 255) continue;
            byte[] a = new byte[argb.length];
            for (int i = 0; i < a.length; i++) a[i] = (byte) (argb[i] >>> 24);
            mask = " /SMask " + doc.stream(dict + "/DeviceGray", a) + " 0 R";
            break;
        }
        if (doc.press != null) {
            image(doc.cmykImage(dict + "/DeviceCMYK" + mask, out -> doc.press.colors.pixels(argb, out)), 1, 1);
            return;
        }
        byte[] rgb = new byte[3 * argb.length];
        int i = 0;
        for (int p : argb) {
            rgb[i++] = (byte) (p >>> 16);
            rgb[i++] = (byte) (p >>> 8);
            rgb[i++] = (byte) p;
        }
        image(doc.stream(dict + "/DeviceRGB" + mask, rgb), 1, 1);
    }

    byte[] content() {
        if (depth != 0) throw new IllegalArgumentException("Unbalanced graphics state");
        return code.toString().getBytes(StandardCharsets.US_ASCII);
    }

    String resources() {
        StringBuilder r = new StringBuilder("/XObject << ");
        for (int id : images) r.append("/I").append(id).append(' ').append(id).append(" 0 R ");
        r.append(">>");
        if(!shades.isEmpty()){
            r.append(" /Shading << ");
            for(int id:shades)r.append("/Sh").append(id).append(' ').append(id).append(" 0 R ");
            r.append(">>");
        }
        if (font != 0) r.append(" /Font << /F ").append(font).append(" 0 R >>");
        return r.toString();
    }
}
