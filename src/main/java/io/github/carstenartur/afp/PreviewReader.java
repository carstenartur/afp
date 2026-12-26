package io.github.carstenartur.afp;

import io.github.carstenartur.afp.render.DocumentReader;
import io.github.carstenartur.afp.render.PageModel;
import io.github.carstenartur.afp.render.PageRenderer;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/** Portable diagnostic preview. Every local font maps to one explicit single-byte, fixed-pitch font. */
public record PreviewReader(String codePage, double size, double advance) implements DocumentReader {
    public PreviewReader {
        if (codePage.length()!=256 || !Double.isFinite(size) || size<=0 || !Double.isFinite(advance) || advance<=0)
            throw new IllegalArgumentException("Expected 256 characters and positive font metrics");
    }

    @Override public void read(InputStream input, PageRenderer receiver) throws IOException {
        new AfpParser().parse(input,new AfpListener() {
            private final PageEnvironment environment=new PageEnvironment();
            private final List<PageModel.Mark> marks=new ArrayList<>();
            private PreviewText text;
            private PtxStream stream;
            private int depth,fields,controls;

            @Override public void beginPageGroup() {
                if (++depth>64) throw new UncheckedIOException(new IOException("Preview group nesting limit"));
            }
            @Override public void endPageGroup() { depth--; }
            @Override public void beginPage() {
                environment.beginPage();
                marks.clear();
                controls=0;
            }
            @Override public void field(StructuredField field) {
                try {
                    if (++fields>250000) throw new IOException("Preview field limit");
                    if (field.flags()!=0) throw new IOException("Unsupported field flags in preview");
                    switch (field.identifier()) {
                        case 0xd3a8c9 -> environment.beginEnvironment();
                        case 0xd3a6af -> environment.descriptor(field);
                        case 0xd3b19b -> environment.textDescriptor(field.body());
                        case 0xd3a9c9 -> environment.endEnvironment();
                        case 0xd3a89b -> {
                            if (!environment.ready()) throw new IOException("Missing preview page geometry");
                            text=new PreviewText(environment.textGeometry());
                            stream=new PtxStream(text);
                        }
                        case 0xd3ee9b -> {
                            byte[] data=field.body();
                            controls+=data.length;
                            if (controls>262144) throw new IOException("Preview page text limit");
                            stream.accept(data);
                        }
                        case 0xd3a99b -> {
                            stream.finish();
                            marks.addAll(text.resolvedMarks());
                            stream=null;
                            text=null;
                        }
                        case 0xd3a8fb,0xd3afc3,0xd3a8c6,0xd3abc3 ->
                            throw new IOException("Images and resource objects require the full renderer");
                        case 0xd3a8a8,0xd3a9a8,0xd3a8ad,0xd3a9ad,0xd3a8af,0xd3a9af,0xd3ab8a -> { }
                        default -> throw new IOException("Unsupported preview field "+Integer.toHexString(field.identifier()));
                    }
                } catch (IOException e) { throw new UncheckedIOException(e); }
            }
            @Override public void endPage() {
                var geometry=environment.geometry();
                environment.endPage();
                try { receiver.render(new PageModel(geometry.width(),geometry.height(),marks)); }
                catch (IOException e) { throw new UncheckedIOException(e); }
            }
        });
    }

    private final class PreviewText extends TextPlacement {
        PreviewText(PageGeometry geometry) {
            super(geometry.inlineScale(),geometry.baselineScale());
            dimensions(geometry.width(),geometry.height());
        }

        @Override public void selectFont(int id) { /* All IDs explicitly share the preview font. */ }

        @Override public void transparentData(byte[] data) throws IOException {
            if (inline==null || baseline==null) throw new IOException("Missing preview text position");
            var value=new StringBuilder(data.length);
            for (byte b:data) value.append(codePage.charAt(b&255));
            logicalText(value.toString(),"monospace",size,run->OptionalDouble.of(run.length()*advance));
        }
    }
}
