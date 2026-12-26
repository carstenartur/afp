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
    private final FormResources.Page overlays;
    private final MatrixBarcode barcode = new MatrixBarcode();
    private final DocumentBudget budget;
    private final BiConsumer<PageModel.Positioned,PageModel.Positioned> relocated;
    PageEnvironment environment = new PageEnvironment();
    F fonts;

    PageInterpreter(FormResources forms, DocumentBudget budget, Supplier<F> newFonts,
                    Supplier<ImageObjectReader> newImage,
                    BiConsumer<PageModel.Positioned,PageModel.Positioned> relocated) {
        this.newFonts = newFonts;
        this.newImage = newImage;
        this.budget = budget;
        this.relocated = relocated;
        overlays = forms == null ? null : forms.new Page();
        environment.beginPage();
        fonts = newFonts.get();
    }

    boolean accept(StructuredField field, Consumer<StructuredField> replay) throws IOException {
        if (image != null) {
            if (field.identifier() == 0xd3a9fb) {
                marks.add(image.finish());
                image = null;
            } else {
                image.field(field);
            }
            return true;
        }
        if (barcode.accept(field, marks, budget)) return true;
        switch (field.identifier()) {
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
            if (!Transform.IDENTITY.equals(overlay.placement())) {
                for (int i = first; i < marks.size(); i++) {
                    var original = marks.get(i);
                    var placed = PageModel.position(original, overlay.placement());
                    marks.set(i, placed);
                    if (original instanceof PageModel.Positioned old) relocated.accept(old, placed);
                }
            }
        } finally {
            environment = outer;
            fonts = bindings;
        }
    }

    PageModel finish() {
        var geometry = environment.geometry();
        environment.endPage();
        return new PageModel(geometry.width(), geometry.height(), marks);
    }
}
