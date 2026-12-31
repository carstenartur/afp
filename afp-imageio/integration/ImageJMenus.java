// SPDX-License-Identifier: MIT
import ij.IJ;
import ij.ImageJ;
import ij.ImagePlus;
import ij.ImageStack;
import ij.Menus;
import ij.WindowManager;
import ij.process.ColorProcessor;
import java.nio.file.Files;

/** Run on a display with the plugin JAR in the ImageJ plugins directory. */
public final class ImageJMenus {
    private static ColorProcessor plane(int rgb) {
        var plane = new ColorProcessor(144, 72);
        plane.setColor(rgb);
        plane.fill();
        return plane;
    }

    private static void check(ImagePlus stack, int pages, int dpi, int rgb) {
        if (stack == null || stack.getStackSize() != pages || stack.getWidth() != dpi
                || stack.getHeight() != dpi / 2 || stack.getCalibration().pixelWidth != 1.0 / dpi
                || (stack.getStack().getProcessor(1).getPixel(10, 10) & 0xffffff) != rgb)
            throw new AssertionError("Unexpected AFP import " + stack + " commands=" + Menus.getCommands().get("AFP print job...") + " log=" + IJ.getLog());
    }

    private static ImagePlus awaitImage() throws InterruptedException {
        for (int i = 0; i < 80; i++) {
            var image = WindowManager.getCurrentImage();
            if (image != null) return image;
            Thread.sleep(25);
        }
        return null;
    }

    public static void main(String[] args) {
        try {
            if (IJ.getInstance() == null) new ImageJ(ImageJ.NO_SHOW);
            IJ.setExceptionHandler(Throwable::printStackTrace);
            String read = "AFP print job...", write = "AFP raster job...";
            if (Menus.getCommands().get(read) == null || Menus.getCommands().get(write) == null)
                throw new AssertionError("Missing AFP commands");
            var directory = Files.createTempDirectory("afp-menu-");
            var path = directory.resolve("stack with spaces.afp");
            try {
                var stack = new ImageStack(144, 72);
                stack.addSlice("Red", plane(0xff0000));
                stack.addSlice("Blue", plane(0x0000ff));
                var source = new ImagePlus("ImageJ test", stack);
                source.show();
                IJ.run(source, write, "resolution=144 slice=0 save=[" + path + "]");
                source.close();
                if (!Files.isRegularFile(path)) throw new AssertionError("Missing AFP job: " + IJ.getLog());
                IJ.run(read, "open=[" + path + "] resolution=144 page=0");
                var job = awaitImage();
                check(job, 2, 144, 0xff0000);
                job.close();
                IJ.run(read, "open=[" + path + "] resolution=72 page=2");
                var page = awaitImage();
                check(page, 1, 72, 0x0000ff);
                page.close();
                IJ.run(read, "open=[" + path + "] resolution=144 page=0 virtual");
                var lazy = awaitImage();
                check(lazy, 2, 144, 0xff0000);
                if (!lazy.getStack().isVirtual()) throw new AssertionError("Expected virtual stack");
                lazy.close();
                IJ.run("AFP embedded raster...", "open=[" + path + "] page=2 image=1");
                var raster = awaitImage();
                if (raster == null || raster.getWidth() != 144 || (raster.getProcessor().getPixel(10, 10) & 0xffffff) != 255)
                    throw new AssertionError("Native IOCA macro failed");
                raster.close();
                System.out.println("ImageJ " + IJ.getVersion() + " AFP stack export and page import passed");
            } finally {
                Files.deleteIfExists(path);
                Files.deleteIfExists(directory);
            }
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }
}
