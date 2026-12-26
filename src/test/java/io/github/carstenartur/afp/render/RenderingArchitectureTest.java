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

    // Existing public contracts are deliberately grandfathered, not arbitrary backend dependencies.
    private static boolean legacyModelContract(Path file, String name) {
        return switch (file.getFileName().toString()) {
            case "SemanticDocumentReader.class" -> name.equals(ROOT + "render/DocumentReader")
                    || name.equals(ROOT + "render/PageRenderer") || name.equals(ROOT + "render/PageModel");
            case "BilevelRaster.class" -> name.equals(ROOT + "render/PageModel")
                    || name.equals(ROOT + "render/PageModel$Image");
            case "DocumentReceiver.class", "GraphicsState.class", "GraphicsState$Clip.class" ->
                    name.equals(ROOT + "render/PageModel") || name.startsWith(ROOT + "render/PageModel$");
            default -> false;
        };
    }

    private static void verify(Path file, String layer) throws IOException {
            var model = ClassFile.of().parse(Files.readAllBytes(file));
            for (var entry : model.constantPool()) {
                if (entry instanceof ClassEntry dependency) {
                    String name = dependency.asInternalName();
                    if (name.startsWith(ROOT)) {
                        assertTrue(name.startsWith(ROOT + "model/")
                                        || (layer.equals("render") && name.startsWith(ROOT + "render/"))
                                        || legacyModelContract(file, name),
                                () -> file + " depends on AFP implementation " + name);
                    }
                }
            }
    }
}
