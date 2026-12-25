package io.github.carstenartur.afp.render;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RenderingArchitectureTest {
    private static final String ROOT = "io/github/carstenartur/afp/";

    @Test void renderingBackendsDoNotDependOnAfpDecoders() throws IOException, URISyntaxException {
        Path classes = Path.of(PageModel.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        for (String layer : new String[]{"render", "model"}) {
            try (var paths = Files.walk(classes.resolve(ROOT + layer))) {
                var classFiles = paths.filter(p -> p.toString().endsWith(".class")).toList();
                assertFalse(classFiles.isEmpty(), layer);
                for (Path file : classFiles) verify(file, layer);
            }
        }
    }

    private static void verify(Path file, String layer) throws IOException {
            var model = ClassFile.of().parse(Files.readAllBytes(file));
            for (var entry : model.constantPool()) {
                if (entry instanceof ClassEntry dependency) {
                    String name = dependency.asInternalName();
                    if (name.startsWith(ROOT)) {
                        assertTrue(name.startsWith(ROOT + "model/") || (layer.equals("render") && name.startsWith(ROOT + "render/")),
                                () -> file + " depends on AFP implementation " + name);
                    }
                }
            }
    }
}
