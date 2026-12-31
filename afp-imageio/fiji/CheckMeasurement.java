// SPDX-License-Identifier: MIT
import ij.IJ;
import ij.ImageJ;
import java.nio.file.Path;

/** Execute the published macro using the installed plugin and example file. */
public final class CheckMeasurement {
    public static void main(String[] args) {
        new ImageJ(ImageJ.NO_SHOW);
        String result = IJ.runMacroFile(Path.of(args[0]).toAbsolutePath().toString(),
                Path.of(args[1]).toAbsolutePath().toString());
        System.out.println(result);
        System.exit("AFP measurement passed".equals(result) ? 0 : 1);
    }
}
