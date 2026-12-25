package io.github.carstenartur.afp;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import io.github.carstenartur.afp.render.PageModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RasterQualityExperimentTest {
    @TempDir Path directory;

    @Test void writesEveryVariantWithVisibleText() throws IOException {
        var page = new PageModel(120, 80, List.of(
                new PageModel.Text(10.25, 30.5, "AFP reference", "SansSerif", 12, 0xff000000)));
        RasterQualityExperiment.writeVariants(page, directory, 1);
        for (var variant : RasterQualityExperiment.Variant.values()) {
            String name = variant.name().toLowerCase(java.util.Locale.ROOT);
            var image = ImageIO.read(directory.resolve(name + "-1.png").toFile());
            assertNotNull(image);
            assertEquals(120, image.getWidth());
            assertEquals(80, image.getHeight());
            boolean visible = false;
            for (int y = 0; y < image.getHeight(); y++)
                for (int x = 0; x < image.getWidth(); x++)
                    visible |= (image.getRGB(x, y) >>> 24) != 0;
            assertTrue(visible, name);
            assertEquals(0, image.getRGB(0, 0));
        }
    }

    @Test void rejectsOversizedPagesBeforeAllocating() {
        var page = new PageModel(3000, 3000, List.of());
        for (var variant : RasterQualityExperiment.Variant.values())
            assertThrows(IOException.class, () -> RasterQualityExperiment.render(page, variant));
    }

    @Test void roundsFractionalPageDimensionsUp() throws IOException {
        var page = new PageModel(10.1, 20.2, List.of());
        var image = RasterQualityExperiment.render(page, RasterQualityExperiment.Variant.QUALITY);
        assertEquals(11, image.getWidth());
        assertEquals(21, image.getHeight());
    }
}
