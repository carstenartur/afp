# User guide

[Home](../README.md) · [Developer guide](developer-guide.md) · [Font reference](foca-resource-architecture.md)

## Run the sample

Use a JDK 25 installation with the desktop module and Maven 3.9 or later. A graphical session is unnecessary. Check that `mvn -version` and `java -version` select the same JDK. Run the [quick start](../README.md#render-your-first-page) from a checkout. The sample constructs its input in memory.

On Windows PowerShell, from the repository root, use the platform classpath separator.

```powershell
mvn -B verify org.apache.maven.plugins:maven-dependency-plugin:3.8.1:build-classpath "-DincludeScope=runtime" "-Dmdep.outputFile=target/classpath.txt"
$dependencies = (Get-Content -Raw target/classpath.txt).Trim()
java -cp "target/classes;$dependencies" examples/RenderAfp.java
```

For a real stream, append its path to the Java command. For example, on Linux or macOS run

```sh
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java "/data/job.afp"
```

The example writes one SVG per page, starting at 1. Treat the directory as incomplete if the program exits with an error. For all-or-nothing publication, render into a temporary directory and publish it only after the reader returns successfully. Output may contain document text and images. Protect it like the input.

## Embed the library

Run `mvn install` in this checkout, then add the following dependency to the consuming application's POM. This alpha is available for local installation without Maven Central. Record the source commit when reproducing a result.

```xml
<dependency>
  <groupId>io.github.carstenartur</groupId>
  <artifactId>afp</artifactId>
  <version>0.1.0-alpha.2</version>
</dependency>
```

### Count pages without rendering

```java
import io.github.carstenartur.afp.AfpListener;
import io.github.carstenartur.afp.AfpParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class CountPages {
    static int count(Path file) throws IOException {
        int[] pages = {0};
        try (var in = Files.newInputStream(file)) {
            new AfpParser().parse(in, new AfpListener() {
                @Override public void endPage() { pages[0]++; }
            });
        }
        return pages[0];
    }
}
```

Use the raw `StructuredField.read` loop when a stream falls outside the grammar. It returns null at a clean end of stream. Do not equate the raw count of begin-page records with successful validation.

### Supply fonts and select a language

```java
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.FontLibrary;
import io.github.carstenartur.afp.model.DocumentLimits;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

class Readers {
    static AfpPageReader japanese(Path font, Path collection) throws IOException {
        var limits = DocumentLimits.DEFAULT;
        var library = FontLibrary.load(List.of(font, collection), limits);
        return new AfpPageReader(limits).withFontLibrary(library)
                .withOpenTypeLanguage("hani", "JAN");
    }
}
```

Provide only approved files. Embedded mappings take precedence. The external index matches full names, including Unicode localized names, and never opens a path supplied by a document. Use `ZHS` for simplified Chinese forms when the font supports them. These tags select font variants. They do not translate text. FOCA raster character sets require matching code pages. See the [font examples](foca-resource-architecture.md).

### Shape complex Unicode text with HarfBuzz

Use this mode when a UCT run needs language-aware substitutions, mark positioning, ligatures or vertical layout. The default reader uses the Java desktop text engine. Native shaping is opt-in. It requires a system HarfBuzz library (7 or newer) and a direct dependency in the consuming application.

```xml
<dependency>
  <groupId>net.java.dev.jna</groupId>
  <artifactId>jna</artifactId>
  <version>5.17.0</version>
</dependency>
```

On Ubuntu install `libharfbuzz0b`. Use a trusted library matching the JVM architecture. On Java 25 with a classpath application, authorize native access with `--enable-native-access=ALL-UNNAMED` only if you trust every component on that classpath. The library never downloads native dependencies from document-supplied locations.

```java
import io.github.carstenartur.afp.AfpPageReader;
import java.util.Map;

class ComplexText {
    static AfpPageReader japanese() {
        return new AfpPageReader()
                .withOpenTypeLanguage("hani", "JAN")
                .withHarfBuzz(Map.of("kern", 1, "liga", 1));
    }
}
```

Use `withHarfBuzz()` for standard feature defaults. To reproduce text from a producer that disables kerning, pass `Map.of("kern", 0)`. Tags are four printable ASCII characters. Each setting applies to the whole shaped run. Results depend on the features in the actual font. An unavailable native engine causes an IOException on the first shaped run. If one grapheme needs multiple linked fonts, supply a font covering the complete grapheme.

Only UCT with glyph processing uses the feature map. Explicit GLC glyphs keep the positions supplied by the producer. TRN retains its AFP placement and spacing rules. For reproducible output record the HarfBuzz, font and JDK versions alongside the reader configuration.

### Select variable axes and color palettes

Use the native setup above with HarfBuzz 7 or later. These settings apply to Unicode fonts, including collection members and linked fonts. Either method enables native rendering. For example, choose a heavier, narrower instance and the first color palette.

```java
import io.github.carstenartur.afp.AfpPageReader;
import java.util.Map;

class FontInstance {
    static AfpPageReader reader() {
        return new AfpPageReader()
                .withFontVariations(Map.of("wght", 650.0, "wdth", 90.0))
                .withColorPalette(0);
    }
}
```

Axis values use the font's design units. For example, `wght` controls weight, `wdth` controls width and `opsz` selects an optical size when present. HarfBuzz ignores axes absent from a font and clamps coordinates to its supported range. Omitting an axis retains its default. Each call replaces the axis map on the returned reader. The original reader remains unchanged.

Palettes are numbered from zero. Native shaping uses palette zero by default. Choose another only when all affected color fonts provide it. Missing palette entries fail during rendering. Solid COLR layers retain order and alpha in SVG and Java2D. See [advanced color glyphs](#advanced-color-glyphs) for additional formats.

For UCT, the same instance supplies substitutions, offsets, advances and outlines. TRN uses instance advances while retaining AFP spacing. GLC uses the requested glyph IDs and AFP placement even if the selected instance changes the glyph width.

### Advanced color glyphs

Use `new AfpPageReader().withHarfBuzz()` and install the optional JNA dependency described above. For the full color profile on Ubuntu 24.04 install the system libraries with the following command.

```sh
sudo apt-get install libharfbuzz0b libcairo2 librsvg2-2
```

| Font source | Output and requirements |
| --- | --- |
| COLR v0 | Solid vector paths with palette colors and alpha |
| COLR v1 | Linear, radial and sweep gradients, clipping, transforms and compositing through HarfBuzz and Cairo |
| OpenType SVG | A selected `glyphN` element in a UTF-8 SVG or gzip-compressed SVG document, through librsvg and Cairo |
| sbix | PNG, JPEG, TIFF and duplicate references with independent bearings |
| CBDT/CBLC | PNG and uncompressed 32-bit premultiplied BGRA |
| EBDT/EBLC | Uncompressed 1, 2, 4 and 8-bit coverage painted in black |

The reader checks COLR v1, SVG and bitmap strikes before layered or monochrome outlines. SVG output embeds regenerated artwork as isolated SVG images. Linear and radial gradients remain gradients. Sweep gradients use 720 colored sectors. Blend modes need CSS compositing support in the viewer. Unsupported operators and oversized vector output use PNG. Masks, images and filters may introduce raster content inside a vector glyph. Java2D uses a six-pixels-per-point snapshot for advanced paints. Bitmap strikes keep their original pixels before placement.

The static OpenType SVG profile supports local styles, palette variables such as `var(--color0, red)`, masks, patterns, markers, filter primitives and embedded PNG or JPEG data. Support depends on librsvg. Scripts, external resources, animation, text, foreign objects and embedded SVG images are rejected. CSS imports and escapes are disabled.

Keep native libraries current and process unfamiliar fonts in an isolated worker. A missing library, an unsafe SVG element, an invalid image or excessive dimensions can stop rendering. See [limits and format details](foca-resource-architecture.md#advanced-color-glyphs).

### Render or transform

The [complete example](../examples/RenderAfp.java) shows stream ownership and one writer per SVG. For Java2D, pass a `Java2DRenderer` constructed with your graphics context. One point is 1/72 inch. Scale by `dpi / 72.0` for raster output and dispose your graphics context. Rotate resolved content with `page.rotated(degrees, pivotX, pivotY)`. Positive angles are clockwise and the viewport stays fixed.

## Supply an AFP resource library

Select resource files explicitly. The library stores immutable fields and can be reused with several jobs. Each reader resolves the resources in a fresh document context. Close the input streams after loading. A resource name never triggers a file or network lookup.

```java
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.AfpResourceLibrary;
import io.github.carstenartur.afp.render.PageRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class ExternalResources {
    static void render(Path job, Path group, Path segment, PageRenderer output) throws IOException {
        AfpResourceLibrary library;
        try (var first = Files.newInputStream(group); var second = Files.newInputStream(segment)) {
            library = AfpResourceLibrary.read(first, second);
        }
        try (var input = Files.newInputStream(job)) {
            new AfpPageReader().read(input, output, library);
        }
    }
}
```

Supply complete MO:DCA resource groups, named resource envelopes, standalone overlays, page segments or complete FOCA objects. For example, pass `AfpResourceLibrary.read(fontSet, codePage, codedFont)` with three caller-owned streams. The coded font is optional for direct character-set and code-page mappings. The library indexes bare objects by the eight-byte name in BFN, BCP or BCF. Files may arrive in any order. Use FontLibrary for raw OpenType files.

For wrapped overlays, map and include the outer resource name. An explicit End Medium Overlay name must match the inner Begin Medium Overlay name. An environment-only overlay adds no marks.

 Resource streams cannot contain document pages. The library accepts at most 64 streams, 100,000 fields and 32,000,000 encoded bytes including synthesized group envelopes. Structural parsing occurs at load time. Duplicate names, unresolved references and unsupported content can fail when the reader indexes or renders the job.

## CMYK image profiles

On the JVM, use `new AfpPageReader().withCmykProfile(profileBytes)` to
convert tiled CMYK JPEG images to sRGB using the Java color management
system. Supply a trusted device profile of at most 16 MiB. It applies to
inline and named images, including images replayed by overlays. Invalid
profiles fail explicitly. The reader never looks up an ICC file by name.

In the browser, expand **External AFP resources**, select the CMYK input
profile, then select the AFP file. The selection applies to one document.
The equivalent API is `openAfp(file, {cmykProfile: profileFile})`.
Both browser runtimes use a local WebAssembly converter. Invalid profiles
stop opening the file. Without a profile both platforms use the device
CMYK approximation.
The option covers IOCA image bands only. It does not interpret embedded AFP
color management resources or change GOCA and text colors. A PDF/A output
intent remains a separate setting.

## Compatibility

| Input | Supported behavior | Boundary |
| --- | --- | --- |
| MO:DCA | Framing, structural events, page groups, selected environments and print-file resources | No blanket interchange-set conformance |
| PTOCA | Positioning, rules, orthogonal axes, selected TRN, UCT and GLC controls | No arbitrary printer control emulation |
| FOCA | Single-byte code pages, raster strikes, selected Type 1 outlines | No general double-byte FOCA support |
| TrueType and OpenType | Embedded or supplied fonts, collections, direct links, vertical metrics, selected Java GSUB features and optional HarfBuzz UCT shaping, variable axes and COLR/CPAL layers | Font-specific features vary. See [details](foca-resource-architecture.md) |
| Images | Selected IOCA objects, named image segments, JPEG containers and [tiled CMYK](external-afp-corpus.md#tile-assembly-and-color-checks) | Uniform resolution and full coverage. Optional JVM and browser ICC conversion |
| Overlays | External or inline definitions, distinct wrapper and object names, orthogonal rotation | Mappings are page-local |
| Page segments | Inline and external BPS/EPS, optional MPS, signed IPS offsets on pages and overlays | Zero object offsets, no IPS triplets or IOB page segments |
| GOCA | Lines, curves, boxes, markers, text, images, patterned areas and gradients | Absolute GPS windows with four mappings. See [graphics coverage](#graphics-coverage) |
| Output | SVG, Java2D, page inspection and experimental [PDF and PDF/A-2b export](pdf.md#try-afp-to-pdf) | Glyph outlines and raster masks are not selectable text. |

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Missing font | Record the resource identifier. Supply the matching font or FOCA pair and check the mapping. |
| Invalid structure | Identify the last complete field using the framing API. Check field lengths and nesting before editing data. |
| Unexpected glyph or line break | Compare the font revision, code page, language, metrics, and direction with the producing system. |
| Resource limit exceeded | Check decoded dimensions and repeated placements. Raise limits only after inspecting a trusted job. |
| Empty or clipped output | Verify coordinates, viewport and page count. Test the synthetic sample first. |

The default per-read budget covers 100 million raster pixels and 64 million encoded bytes. The default outline budget is one million segments, including repeated placements. For the pinned large xAFP inputs the JVM check uses `new DocumentLimits(100_000_000L, 64_000_000L, 8_000_000)`. Increase limits only for trusted inputs. For repeated photographs, pass one `Java2DRenderer.PhotoCache` to successive Java2D renderers within a document. It retains up to 256 decoded JPEGs totaling at most 16 million pixels. RasterRenderSession shares this cache between pages. Without an explicit interpolation hint, the renderer filters strongly reduced JPEGs in successive half-size steps. The cache keeps a single resolution per photograph and decodes the original again when needed for zooming.

For a fixed pixel viewport use `new Java2DRenderer(graphics, photos).renderFitted(page, width, height)`. It centers the page with uniform scaling like SVG’s default xMidYMid meet. This matters when exact paper dimensions fall between pixels. For a fixed physical scale continue to set the Graphics2D transform and call `render(page)`.

Additional limits apply to chains and shaping. These bounds do not cap JVM heap or CPU time. Isolate processing of unknown files. See [security guidance](../SECURITY.md).

### GOCA device width

For Apache FOP's default 2.5 line width correction, use
`reader.read(input, renderer, library, 0.4)` with an AfpPageReader and
an AfpResourceLibrary (EMPTY if unused). The fourth argument supplies a
fallback in points. A positive normal width in the descriptor wins.
The existing three-argument overload uses one graphics unit. Choose the
profile from the producer settings. AFP line multipliers alone do not
identify a producer.

### Graphics coverage

Object areas support position and trim, scale to fit (default), center and
trim, and asymmetric scale to fill. Origin offsets, axis rotation and
clipping compose with page segment or overlay placement. A legacy zero
mapping is accepted for exact-size windows. The GPS resolution must be
equal on both axes. Both ten-inch and ten-centimetre bases are supported.

- Text uses the configured device font on the JVM and the IBM500 preview
  font in the browser. The JVM can also use explicitly resolved local
  FontResource entries. Unresolved GOCA character sets fail. Cell placement
  assumes a 0.6 em advance on Java unless a cell size is specified. Font
  appearance and marker shape are device dependent.
- Bilevel images use transparent background and one padded row per GIMD.
  Standard dotted and hatch fills use an eight-pixel tile with preview
  spacing. Custom patterns currently require one bilevel image covering
  the exact tile window. Arbitrary nested drawing content and full-color
  pattern definitions are unsupported.
- Linear and concentric point-to-ellipse radial gradients accept 8-bit RGB
  stops in strictly increasing order inside the endpoints. Both ends must
  specify the same pad, repeat or reflect mode. Two moving circles, hard
  stops, separate spread modes and palette-based spot colors remain open.
- Device CMYK is approximate without a printer profile. The preview
  assumes black default ink and white medium. Attribute changes within
  area boundaries and more complex resource mappings remain restricted.

The [external checks](external-afp-corpus.md#large-graphics-checks) describe
which comparisons use original files, extracted objects or generated AFP.
