package io.github.carstenartur.afp;

import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.model.Transform;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Common logical page lifecycle. Each overlay has its own environment and font bindings. */
final class PageInterpreter<F> {
    final List<PageModel.Mark> marks = new ArrayList<>();
    private final Supplier<F> newFonts;
    private final Supplier<ImageObjectReader> newImage;
    private ImageObjectReader image;
    private GocaReader graphics;
    private final GocaText.Decoder decoder;
    private final double normalWidth;
    private final FormResources.Page overlays;
    private final MatrixBarcode barcode = new MatrixBarcode();
    private final DocumentBudget budget;
    private final BiConsumer<PageModel.Positioned,PageModel.Positioned> relocated;
    PageEnvironment environment = new PageEnvironment();
    F fonts;

    PageInterpreter(FormResources forms, DocumentBudget budget, double normalWidth, GocaText.Decoder decoder, Supplier<F> newFonts,
                    Supplier<ImageObjectReader> newImage,
                    BiConsumer<PageModel.Positioned,PageModel.Positioned> relocated) {
        this.decoder = decoder;
        this.normalWidth = normalWidth;
        this.newFonts = newFonts;
        this.newImage = newImage;
        this.budget = budget;
        this.relocated = relocated;
        overlays = forms == null ? null : forms.new Page();
        environment.beginPage();
        fonts = newFonts.get();
    }

    boolean accept(StructuredField field, Consumer<StructuredField> replay) throws IOException {
        if (graphics != null) {
            graphics.field(field);
            if (field.identifier() == 0xd3a9bb) {
                graphics.finish(marks,decoder);
                graphics = null;
            }
            return true;
        }
        if (image != null) {
            if (field.identifier() == 0xd3a9fb) {
                marks.add(image.finish(environment.geometry()));
                image = null;
            } else {
                image.field(field);
            }
            return true;
        }
        if (barcode.accept(field, marks, budget)) return true;
        switch (field.identifier()) {
            case 0xd3a8bb -> {
                if (!environment.ready()) throw new IOException("Missing graphics context");
                graphics = new GocaReader(budget,normalWidth,environment.geometry());
                graphics.field(field);
            }
            case 0xd3b15f -> {
                if (overlays == null || !environment.inEnvironment()) throw new IOException("Missing segment context");
                overlays.mapSegments(field.body());
            }
            case 0xd3af5f -> {
                if (overlays == null || !environment.ready()) throw new IOException("Missing segment context");
                var segment = overlays.segment(field.body(), environment.geometry());
                replaySegment(segment, replay);
            }
            case 0xd3a8fb -> {
                if (!environment.ready()) throw new IOException("Unexpected image object");
                image = newImage.get();
            }
            case 0xd3a8c9 -> environment.beginEnvironment();
            case 0xd3a6af -> environment.descriptor(field);
            case 0xd3b19b -> environment.textDescriptor(field.body());
            case 0xd3a9c9 -> environment.endEnvironment();
            case 0xd3abd8 -> {
                if (overlays == null || !environment.inEnvironment())
                    throw new IOException("Missing overlay mapping context");
                overlays.map(field.body());
            }
            case 0xd3afd8 -> {
                if (overlays == null || !environment.ready()) throw new IOException("Missing overlay context");
                include(overlays.include(field.body(), environment.geometry()), replay);
            }
            default -> { return false; }
        }
        return true;
    }

    // MO:DCA figure 30. Each object independently selects IPS or page origin.
    private void replaySegment(FormResources.Inclusion segment, Consumer<StructuredField> replay) throws IOException {
        int first = marks.size();
        boolean pageRelative = false;
        boolean barcodeObject = false;
        for (var item : segment.fields()) {
            int id = item.identifier();
            if (id == 0xd3a8eb) barcodeObject = true;
            if (id == 0xd3ac6b) {
                byte[] b = item.body();
                if (b.length != 24 || (b[23] != 0 && b[23] != 1))
                    throw new IOException("Unsupported segment reference system");
                for (int i=2;i<8;i++) if (b[i]!=0) throw new IOException("Nonzero segment object offset");
                pageRelative = b[23] == 1;
                // The individual decoders consume local coordinates after placement is resolved.
                b[23] = (byte)(barcodeObject ? 1 : 0);
                item = new StructuredField(id,0,0,b);
            }
            replay.accept(item);
            if (id == 0xd3a9fb || id == 0xd3a9bb || id == 0xd3a9eb) {
                if (!pageRelative) place(first, segment.placement());
                first = marks.size();
                pageRelative = false;
                barcodeObject = false;
            }
        }
    }

    private void include(FormResources.Inclusion overlay, Consumer<StructuredField> replay) {
        var outer = environment;
        var bindings = fonts;
        int first = marks.size();
        try {
            environment = new PageEnvironment();
            environment.beginPage();
            fonts = newFonts.get();
            overlay.fields().forEach(replay);
            environment.endPage();
            place(first, overlay.placement());
        } finally {
            environment = outer;
            fonts = bindings;
        }
    }

    private void place(int first, Transform placement) {
        if (!Transform.IDENTITY.equals(placement)) {
            for (int i = first; i < marks.size(); i++) {
                var original = marks.get(i);
                var placed = PageModel.position(original, placement);
                marks.set(i, placed);
                if (original instanceof PageModel.Positioned old) relocated.accept(old, placed);
            }
        }
    }

    PageModel finish() {
        var geometry = environment.geometry();
        environment.endPage();
        return new PageModel(geometry.width(), geometry.height(), marks);
    }
}
