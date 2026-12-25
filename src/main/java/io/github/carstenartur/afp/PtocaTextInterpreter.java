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
    private Integer inline;
    private Integer baseline;

    public PtocaTextInterpreter(Charset charset, String fontFamily, double fontSize,
                                double inlineScale, double baselineScale) {
        this.charset = Objects.requireNonNull(charset);
        this.fontFamily = Objects.requireNonNull(fontFamily);
        if (!Double.isFinite(fontSize) || fontSize <= 0 || !Double.isFinite(inlineScale)
                || inlineScale <= 0 || !Double.isFinite(baselineScale) || baselineScale <= 0) {
            throw new IllegalArgumentException("Invalid text metrics");
        }
        this.fontSize = fontSize;
        this.inlineScale = inlineScale;
        this.baselineScale = baselineScale;
    }

    @Override public void absoluteInline(int coordinate) { inline = coordinate; }
    @Override public void absoluteBaseline(int coordinate) { baseline = coordinate; }

    @Override public void transparentData(byte[] data) throws IOException {
        if (inline == null || baseline == null) {
            throw new IOException("Text requires explicit inline and baseline position");
        }
        String text = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
        marks.add(new PageModel.Text(inline*inlineScale, baseline*baselineScale,
                text,fontFamily,fontSize,0xff000000));
        // No font metrics yet: require a fresh inline position for the next run.
        inline = null;
    }

    public List<PageModel.Text> marks() { return List.copyOf(marks); }
}
