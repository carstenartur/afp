package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;

/** Per-object IOCA decoding and placement, sharing the document allocation budget. */
final class ImageObjectReader {
    private final IocaImageReader image = new IocaImageReader(16_000_000, true);
    private final ObjectEnvironment environment = new ObjectEnvironment();

    ImageObjectReader(DocumentBudget budget) {
        image.documentBudget(budget);
    }

    void field(StructuredField field) throws IOException {
        switch (field.identifier()) {
            case 0xd3a8c7 -> environment.begin();
            case 0xd3a6c3 -> environment.descriptor(field.body());
            case 0xd3acc3 -> environment.position(field.body());
            case 0xd3a9c7 -> environment.end();
            case 0xd3eefb -> {
                environment.data();
                IocaParameterReader.read(field.body(), image);
            }
            default -> throw new IOException("Unexpected image field");
        }
    }

    PageModel.Mark finish() throws IOException {
        var area = environment.area();
        return area.isPresent() ? image.finish(area.get()) : image.finish(0, 0);
    }
}
