// SPDX-License-Identifier: MIT
/** Run the same menu checks with the ImageJ2 user interface and the installed Fiji plugins. */
public final class FijiMenus {
    public static void main(String[] args) {
        net.imagej.patcher.LegacyInjector.preinit();
        var host = new net.imagej.ImageJ();
        host.ui().showUI();
        if (!host.ui().isVisible() || ij.IJ.getInstance() == null)
            throw new AssertionError("Fiji must start its legacy ImageJ UI");
        ImageJMenus.main(args);
    }
}
