package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import io.github.carstenartur.afp.render.PageModel;

/** Explicitly configured initial text subset; no implicit font or code-page substitution. */
public final class PtocaTextInterpreter implements PtocaReader.Listener {
    private final Charset charset;
    private final String fontFamily;
    private final double fontSize;
    private final double inlineScale;
    private final double baselineScale;
    private final List<PageModel.Text> marks = new ArrayList<>();
    private Double inline;
    private final io.github.carstenartur.afp.model.FontResource font;
    private Double baseline;

    public PtocaTextInterpreter(Charset charset, String fontFamily, double fontSize,
                                double inlineScale, double baselineScale) {
        this(new io.github.carstenartur.afp.model.FontResource(fontFamily, charset, fontSize, java.util.Map.of()), inlineScale, baselineScale);
    }

    public PtocaTextInterpreter(io.github.carstenartur.afp.model.FontResource font, double inlineScale, double baselineScale) {
        this.font = Objects.requireNonNull(font);
        Charset charset = font.charset();
        String fontFamily = font.family();
        double fontSize = font.size();
        this.charset = charset;
        this.fontFamily = Objects.requireNonNull(fontFamily);
        if (!Double.isFinite(fontSize) || fontSize <= 0 || !Double.isFinite(inlineScale)
                || inlineScale <= 0 || !Double.isFinite(baselineScale) || baselineScale <= 0) {
            throw new IllegalArgumentException("Invalid text metrics");
        }
        this.fontSize = fontSize;
        this.inlineScale = inlineScale;
        this.baselineScale = baselineScale;
    }

    @Override public void absoluteInline(int coordinate) { inline = coordinate * inlineScale; }
    @Override public void relativeInline(int displacement) throws IOException {
        if (inline == null) throw new IOException("Relative movement requires known inline position");
        double next = inline + displacement * inlineScale;
        if (!Double.isFinite(next)) throw new IOException("Invalid inline position");
        inline = next;
    }
    @Override public void absoluteBaseline(int coordinate) { baseline = coordinate * baselineScale; }

    @Override public void relativeBaseline(int displacement) throws IOException {
        if (baseline == null) throw new IOException("Relative movement requires known baseline position");
        double next = baseline + displacement * baselineScale;
        if (!Double.isFinite(next)) throw new IOException("Invalid baseline position");
        baseline = next;
    }

    @Override public void transparentData(byte[] data) throws IOException {
        if (inline == null || baseline == null) {
            throw new IOException("Text requires explicit inline and baseline position");
        }
        String text = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
        marks.add(new PageModel.Text(inline, baseline,
                text,fontFamily,fontSize,0xff000000));
        var advance = font.advance(text);
        inline = advance.isPresent() && Double.isFinite(inline + advance.getAsDouble())
                ? inline + advance.getAsDouble() : null;
    }

    public List<PageModel.Text> marks() { return List.copyOf(marks); }
}
