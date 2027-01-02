package io.github.carstenartur.afp;

import java.io.IOException;
import io.github.carstenartur.afp.model.DocumentBudget;
import io.github.carstenartur.afp.render.PageModel;

/** Per-object IOCA decoding and placement, sharing the document allocation budget. */
final class ImageObjectReader {
    private final IocaDecoder image;
    private boolean standardPosition;
    private final ObjectEnvironment environment = new ObjectEnvironment();
    private final IocaParameterReader.Stream parameters;

    ImageObjectReader(DocumentBudget budget,IocaDecoder image) {
        this.image=image;
        parameters=new IocaParameterReader.Stream(image);
        image.documentBudget(budget);
    }

    void field(StructuredField field) throws IOException {
        switch (field.identifier()) {
            case 0xd3a8c7 -> environment.begin();
            case 0xd3a6c3, 0xd3a66b -> environment.descriptor(field.body());
            case 0xd3acc3, 0xd3ac6b -> {
                standardPosition=field.identifier()==0xd3ac6b;
                environment.position(field.body());
            }
            case 0xd3abfb -> environment.mapping(field.body());
            case 0xd3a6fb -> {
                environment.imageDescriptor(field.body());
                image.presentation(environment.imageDescriptor());
            }
            case 0xd3a9c7 -> environment.end();
            case 0xd3eefb -> {
                environment.data();
                parameters.accept(field.body());
            }
            default -> throw new IOException("Unexpected image field");
        }
    }

    PageModel.Image finish() throws IOException {
        return finish(null);
    }

    PageModel.Image finish(PageGeometry page) throws IOException {
        parameters.finish();
        // Keep legacy D3ACC3 and standalone images in their existing coordinate system.
        var area = environment.area(standardPosition ? page : null);
        if(environment.imageDescriptor()!=null && !environment.imageDescriptor().equals(image.imageSize()))
            throw new IOException("Unsupported differing image presentation space");
        return area.isPresent() ? image.finish(area.get()) : image.finish(0, 0);
    }
}
