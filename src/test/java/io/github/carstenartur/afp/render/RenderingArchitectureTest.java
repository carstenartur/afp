package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RenderingArchitectureTest {
    private static final String ROOT = "io/github/carstenartur/afp/";

    @Test void renderingBackendsDoNotDependOnAfpDecoders() throws IOException {
        for (Class<?> type : new Class<?>[]{PageModel.class, PageRenderer.class,
                Java2DRenderer.class, SvgRenderer.class, RasterImages.class}) {
            verify(type);
            for (Class<?> nested : type.getDeclaredClasses()) verify(nested);
        }
    }

    private static void verify(Class<?> type) throws IOException {
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        try (var input = type.getResourceAsStream(resource)) {
            assertNotNull(input, resource);
            var model = ClassFile.of().parse(input.readAllBytes());
            for (var entry : model.constantPool()) {
                if (entry instanceof ClassEntry dependency) {
                    String name = dependency.asInternalName();
                    if (name.startsWith(ROOT)) {
                        assertTrue(name.startsWith(ROOT + "render/") || name.startsWith(ROOT + "model/"),
                                () -> type.getName() + " depends on AFP implementation " + name);
                    }
                }
            }
        }
    }
}
