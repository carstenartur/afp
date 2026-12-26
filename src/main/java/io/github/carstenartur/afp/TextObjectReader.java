package io.github.carstenartur.afp;

import java.io.IOException;
import java.util.List;
import io.github.carstenartur.afp.model.FontResource;
import io.github.carstenartur.afp.render.PageModel;

/** Per-object PTOCA interpreter with page-local font mappings and axis scales. */
final class TextObjectReader {
    private final PtocaTextInterpreter interpreter;
    private final PtocaReader.Runs runs=new PtocaReader.Runs();

    TextObjectReader(FontResource font, PageGeometry geometry, PageFontResources fonts) {
        interpreter = new PtocaTextInterpreter(font, geometry.inlineScale(), geometry.baselineScale());
        interpreter.dimensions(geometry.width(),geometry.height());
        fonts.configure(interpreter);
    }

    void data(byte[] body) throws IOException {
        PtocaReader.read(body,interpreter,runs);
    }

    void finish(List<PageModel.Mark> marks) throws IOException {
        runs.flush(interpreter);
        marks.addAll(interpreter.resolvedMarks());
    }
}
