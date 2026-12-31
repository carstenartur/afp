# AFP with Java ImageIO and ImageJ

Use the optional MIT-licensed `afp-imageio` module to open an AFP print job as
a series of images, read a standalone IOCA image or send pixels to an AFP
workflow. The writer creates a new raster job. For searchable text, original
fields, fonts, recipient tags and finishing instructions, use the
[native AFP tools](native-afp.md).

The plugin uses [Document Core](document-core.md) through Maven.
Keep a single version of each shared module on the host class path.

## Build and run the example

Use JDK 25 and Maven from the repository root. This is a development build.
Install both modules from the same checkout before using the dependency below.
The Java CI artifacts contain the plugin and the AFP library separately.

```sh
mvn -B -f afp-imageio/reactor.xml -pl :afp-imageio -am install \
  org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="afp-imageio/target/afp-imageio-0.1.0-alpha.3.jar:target/afp-0.1.0-alpha.3.jar:$(cat target/classpath.txt)"
work=$(mktemp -d)
java -cp "$cp" examples/ImageIOPages.java "$work/demo"
```

[ImageIOPages.java](../examples/ImageIOPages.java) creates two 2 × 1 inch
pages at 300 dpi with Group 4 compression, reopens the job, checks the
dimensions and saves the second page as PNG. It requires a new output directory.

```xml
<dependency>
  <groupId>io.github.carstenartur</groupId>
  <artifactId>afp-imageio</artifactId>
  <version>0.1.0-alpha.3</version>
</dependency>
```

Keep both ImageIO service files when assembling an application JAR. Ordinary
ImageIO use needs no ImageJ, Fiji, Apache FOP or PostScript interpreter.
The browser viewer uses its own entry points.

## Read a page or an IOCA object

`ImageIO.read(file)` opens the first page at 72 dpi. The readers inspect the
first structured field and restore the stream position. Use a seekable
file for large jobs. A stream backed by an input cache can retain the whole
source in memory or on disk.

Use this fragment with a known AFP job and the imports from the example.
Java page indices start at zero. The requested region and sampling
steps are in pixels at the selected resolution.

```java
try (var in = new FileImageInputStream(job)) {
    var reader = (AfpImageReader) ImageIO.getImageReaders(in).next();
    try {
        reader.setInput(in);
        int last = reader.getNumImages(true) - 1;
        if (last < 0) throw new IOException("Empty job");
        var param = reader.getDefaultReadParam();
        param.setDpi(300);
        param.setSourceSubsampling(2, 2, 0, 0);
        var page = reader.read(last, param);
        var thumbnail = reader.readThumbnail(last, 0);
        var bounds = reader.getImageMetadata(last);
        System.out.println(bounds.widthPt() + " pt");
    } finally {
        reader.dispose();
    }
}
```

* `getNumImages(false)` can return −1 before indexing. The first lookup scans
  the structured fields for page offsets, resources and medium maps. Only the
  selected page needs decoding. Keep the underlying file unchanged.
* `getWidth` and `getHeight` describe the default 72 dpi view.
  `AfpImageReadParam` extends the shared Document Core `DocumentReadParam`
  and accepts 1–1200 dpi. Use `setPageReader` for custom fonts, code pages
  and colour handling, and `setResources` for an explicit `AfpResourceLibrary`.
  The default fallback uses IBM500 and a 10 pt monospaced font.
* The standalone IOCA provider accepts an image object from BIM through EIM.
  It keeps native pixel dimensions at any dpi. Normal reads return ARGB.
  For native CMYK use `readIocaImage()`, then `hasCmyk()` and `ink(index)`.
* The generated thumbnail fits within 256 × 256 pixels. Read-only
  `AfpImageMetadata` reports physical size in points, one-based document
  number (zero for standalone IOCA), group depth and native CMYK availability
  for standalone objects. The standard `javax_imageio_1.0` tree reports
  millimetres per pixel. Names, notes and recipient tags are excluded.

## Write raster pages

Use `ImageIO.write(image, "AFP", file)` for a single page at 72 dpi. Check
the boolean return value. For a sequence call `prepareWriteSequence(null)`,
then `writeToSequence` once per page and finally `endWriteSequence()`.
Supply a fresh output and dispose the writer after closing the stream. DPI
determines physical size. For example, 600 pixels at 300 dpi cover two inches.

```java
var options = writer.getDefaultWriteParam();
options.setDpi(300);
options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
options.setCompressionType("JPEG");
options.setCompressionQuality(0.9f);
writer.writeToSequence(new IIOImage(image, null, null), options);
```

| Compression | Pixel formats | Effect |
| --- | --- | --- |
| Disabled or `None` | Monochrome, gray, RGB, CMYK | Lossless for the chosen samples. Four opaque eight-bit CMYK components are stored as separate process planes. |
| `CCITT T.6` | Monochrome | Lossless Group 4 after thresholding. Use binary originals for line work. |
| `JPEG` | Gray, RGB | Lossy. Select quality explicitly for reproducible settings. |

`AfpImageWriteParam.PixelFormat` supports `AUTO`, `MONOCHROME`, `GRAY`,
`RGB` and `CMYK`. AUTO recognises black-and-white palettes, gray, RGB and
native CMYK. Gray byte values are preserved as intensities. Conversion to
monochrome or eight-bit samples can lose information. Transparency is
composited over white. Supply a four-channel byte component image for CMYK.
Incompatible combinations fail. The writer ignores supplied metadata.

## Memory and cancellation

The reader renders in strips while retaining the selected page model and
destination. Cropping or subsampling reduces the destination allocation.
The full source geometry still counts towards the rendering limits. The
writer flushes bands of at most 128 rows and one million pixels. Its source
image and any application buffers also use memory.

| Operation | Limit |
| --- | --- |
| AFP index | 1,000,000,000 bytes, 4 million fields, 100,000 pages, 64 levels of page groups |
| Indexed ranges | 192 MB per page, 4,096 file resource groups and 64 MB of resource data in total |
| AFP view | 16,384 pixels per axis and 100 million source pixels. The destination is limited to 40 million pixels. |
| ImageIO output | 16,384 pixels per axis and 40 million pixels per page, up to 100,000 pages. The reader's total byte limit still applies when reopening large jobs. |

Attach an `IIOReadProgressListener` or `IIOWriteProgressListener` and call
`abort()` to stop rendering or writing at a progress boundary. Discard a
partial image or file after cancellation or failure. Use a temporary file
and move it into place only after successful completion.

## ImageJ and Fiji

Use an ImageJ 1.x host or Fiji with ImageJ 1.x compatibility on JDK 25.
Place the plugin in `plugins/AFP_ImageIO.jar` and make the matching AFP JAR
and its runtime dependencies available on the host class path (in Fiji,
use `jars/`). Avoid duplicate versions. The host supplies ImageJ. Restart
the host to register both commands.

1. Choose **File → Import → AFP print job...** and select a resolution and
   page. Use zero for all pages. The result is a calibrated RGB stack in inches.
2. Choose **File → Save As → AFP raster job...** to write the selected slice
   or all slices to a new file. Existing files are protected.

Page and slice selections start at one. All pages in a stack must have the
same physical size. The stack limit is 4,096 slices and 40 million pixels
in total. Select one page at a time for mixed paper sizes. Batch applications
can call the same adapters without opening a window.

```java
var stack = AfpImporter.open(sourcePath, 300, 0);
AfpExporter.write(stack, outputPath, 300, 0);
```

Both classes are in `io.github.carstenartur.afp.imagej`. The
[menu check](../afp-imageio/integration/ImageJMenus.java) exercises the commands,
calibration, slice order and single-page selection on a display.
With the plugin installed in a trusted Linux Fiji distribution, run
`bash afp-imageio/integration/fiji.sh /path/to/Fiji.app` on a display to
repeat the checks through the ImageJ2 desktop and its legacy menus.

## Compatibility checks

* [PhotographerCheck](../afp-imageio/integration/PhotographerCheck.java) compares
  the real focus stack result for the same RGB frames in PNG and AFP. Pass
  decoded frames to `ImageJStackMerger.mergeImages`. The byte-array entry point
  expects gray input.
* [PostScriptCheck](../afp-imageio/integration/PostScriptCheck.java) puts both
  providers on one class path and uses the same Document Core resolution
  settings. Install the JavaPostScript provider only in a process for trusted
  documents. Its ImageIO support can execute PostScript automatically.
* [FopCheck](../afp-imageio/integration/FopCheck.java) runs in the Apache FOP
  interoperability workflow. It compares two generated pages with PDF geometry,
  the core renderer and a lossless AFP round trip.

Run the first two checks with the corresponding project's compiled classes
and dependencies added to the example class path. For example, set
`pscp` to the JavaPostScript ImageIO and interpreter class path and run
`java -cp "$cp:$pscp" afp-imageio/integration/PostScriptCheck.java`.

## Verify a shared installation

Use one thin plugin and one interpreter JAR per format, plus a single copy
of each shared dependency. A JavaPostScript standalone JAR bundles its
own dependencies for isolated installations. Keep it out of this combined
class path.

From an AFP checkout next to JavaPostScript and document-core, build the
adapters and run the [joint check](../afp-imageio/integration/check-pair.sh)
with JDK 25. The external writer is an independent example.

```sh
mvn -B -f integration/ci.xml verify org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
python3 integration/check-packaging.py
(cd ../JavaPostScript && mvn -B install && bash scripts/build-plugins.sh)
mvn -B -f ../document-core/pom.xml -pl :document-core -am install
mvn -B -f ../document-core/examples/external-writer/pom.xml package
bash afp-imageio/integration/check-pair.sh ../JavaPostScript ../document-core/examples/external-writer
```

The check inspects class ownership and service descriptors, compares pixels
and page alignment in both loading orders, and verifies that the sample
cannot execute a PostScript input without permission. The independent
writer uses the installed core from the matching Document Core checkout.
Choose the same version as the [release repository](document-core.md#building-the-consumers).

To exercise the adapters together in a host, run the
[ImageJ and Fiji pair check](../afp-imageio/integration/check-fiji-pair.sh)
with a trusted installation that does not already contain these plugins.
It builds a temporary installation. The headless check imports a two-page
PostScript fixture, exports the stack to AFP, and verifies pixel data,
dimensions and calibration after reading the AFP result.

```sh
bash afp-imageio/integration/check-fiji-pair.sh ../JavaPostScript /path/to/Fiji.app --headless
```

For ImageJ 1.x pass a path to `ij.jar` in place of the Fiji directory.
With a display, omit `--headless` to test the menu commands.
