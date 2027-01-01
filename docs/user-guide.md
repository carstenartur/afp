# User guide

[Project home](../README.md) · [Documentation](README.md) · [Java recipes](cookbook.md) · [Compatibility](compatibility.md) · [Developer guide](developer-guide.md) · [Troubleshooting](#troubleshooting)

Choose the result you need from an Advanced Function Presentation (AFP)
file. This guide follows the checked-out source. For a packaged build,
check its [version](compatibility.md#versions) before using a newer API.
The [npm module](npm.md) and full viewer have different entry points.

| Goal | Start here | What you get |
| --- | --- | --- |
| Preview a document | [Browser gallery](browser-rendering.md#afp-gallery) | Local page selection without installing Java |
| Render pages in Java | [Run the sample](#run-the-sample) | One SVG per page |
| Inspect a print stream | [Count pages](#count-pages-without-rendering) | Structural events without font resolution |
| Diagnose a writer | [Validate a file](validator.md) | Byte offsets, rule references and a JSON report for supported checks |
| Export attributes | [Inspect fields](field-inspection.md#export-decoded-attributes) | Logical tags, index entries and optional [private NOPs](nop-profiles.md) |
| Convert to PDF | [PDF example](pdf.md#try-afp-to-pdf) | A searchable test page and a command for your own input |
| Split a job | [Check group boundaries](cookbook.md#check-recipient-ranges) | [PDF per recipient and manifests](production.md#separate-recipients) |
| Prepare for printing | [Review output targets](compatibility.md#output-targets) | PCL, PWG Raster and IPP, experimental PDF/X-4 and PDF/VT-1 |
| Extract text and positions | [Docling adapter](../tools/docling/README.md) | JSON with text runs and picture regions, optionally including tables and image data |
| Read an image object | [Standalone images](#standalone-images) | The decoded raster without a page wrapper |

## Run the sample

Use JDK 25 with `java.desktop` and Maven 3.9 or later. A graphical session
is optional. Run `mvn -version` and `java -version` to check that both use
the same JDK. Run the following commands from the repository root.

### Linux and macOS

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
AFP_CP="target/classes:$(cat target/classpath.txt)"
java -cp "$AFP_CP" examples/RenderAfp.java
```

### Windows PowerShell

```powershell
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath "-DincludeScope=runtime" "-Dmdep.outputFile=target/classpath.txt"
$dependencies = (Get-Content -Raw target/classpath.txt).Trim()
$AFP_CP = "target/classes;$dependencies"
java -cp "$AFP_CP" examples/RenderAfp.java
```

The [example](../examples/RenderAfp.java) creates its input in memory.
Expect `Pages rendered = 1`. Open `page-1.svg` in the printed directory
and look for **Hello, AFP!** near the top left.

### Render your own file

In the same shell, replace the path with a self-contained AFP document.

```sh
java -Djava.awt.headless=true -cp "$AFP_CP" examples/RenderAfp.java "path/to/job.afp"
```

The sample supplies an IBM500 font for the built-in text. File mode
uses a strict reader. If a job relies on the printer's fonts, code pages
or overlays, [supply those resources](#supply-an-afp-resource-library).

> **Protect the output.** Each run creates a directory. Earlier pages may
> already exist when a later page fails. Publish the directory only after
> a successful exit. SVG files can contain private text and images.

### Convert or extract

The [PDF guide](pdf.md#export-on-the-jvm) covers the JVM exporter, its
embeddable TrueType font and the optional PDF/A-2b check. The
[Docling adapter](../tools/docling/README.md) reads AFP directly and
returns text and estimated bounding boxes in display order by default.
For invoices, try `--reading-order rows --detect-tables`. For two-column
articles, use `--reading-order columns` alone. These options infer layout
from positions. Review the result, especially where text is rotated or
one cell spans several lines. There is no OCR.

Use `--embed-images` to include PNG or JPEG data. The JSON can then contain
uncropped pixels and image metadata. Treat it as sensitive and plan for
the extra memory needed to store the full document.

Both tools accept repeated `--font NAME=CHARSET` options. For example,
use `--font MYFONT=Big5` only if you know the corresponding AFP font
uses Big5. Match the exact coded-font name or `CHARACTERSET/CODEPAGE`
key. These bindings select character decoding with approximate metrics.
For faithful placement, obtain the source fonts and code pages.

## Embed the library

Run `mvn -B install` in the checkout to install the thin AFP JAR in
your local Maven repository. Add this dependency to the application POM.

```xml
<dependency>
  <groupId>io.github.carstenartur</groupId>
  <artifactId>afp</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

The source tree and a published release can share the same Maven
version. Record `git rev-parse HEAD` with the build. When combining AFP
with JavaPostScript, [use compatible modular builds](developer-guide.md#build-with-javapostscript).
The development JAR needs its Maven dependencies at runtime. Import
the [Document Core BOM](document-core.md#building-the-consumers) from
Maven Central when using shared modules directly. Keep the older tagged release
with embedded core classes in a separate installation.
The [cookbook](cookbook.md#prepare-the-sample) uses one generated job to
walk through field inspection, recipient checks, splitting and comparison.

### Count pages without rendering

Use `AfpParser` to follow document structure. Count a page at its end
and use the result only when the entire parse completes.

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

For an unknown stream, call `StructuredField.read(input)` repeatedly
until it returns `null` at a clean end. That API preserves complete
records, including unknown bodies. A begin-page marker alone says
nothing about nesting, missing resources or rendering.

### Render or transform

Pass a page receiver to `AfpPageReader.read`. The reader delivers one
resolved page at a time and leaves the input stream open. Retain only
the pages you need. See [RenderAfp.java](../examples/RenderAfp.java)
for a complete example with a separate writer per SVG.

| Output | How to place the page |
| --- | --- |
| Physical size | Scale a `Graphics2D` context by `dpi / 72.0`, call `new Java2DRenderer(graphics).render(page)`, then dispose the context. |
| Fixed pixel viewport | Call `new Java2DRenderer(graphics, photos).renderFitted(page, width, height)` for centered uniform scaling. |
| Rotated content | Call `page.rotated(degrees, pivotX, pivotY)`. Positive angles are clockwise. The viewport stays fixed. |
| High-resolution raster | Use [banded output](document-jobs.md#connecting-inputs-and-outputs) to consume strips as they become available. |

### Standalone images

A Begin Image through End Image object (BIM–EIM) can occur on its own.
Read exactly one object from a fresh stream. The image retains its pixel
dimensions separately from its physical size in points.

```java
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.afp.render.PageModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class StandaloneImageExample {
    static PageModel.Image decode(Path object) throws IOException {
        try (var in = Files.newInputStream(object)) {
            return new AfpPageReader().readImage(in);
        }
    }
}
```

`readImage` uses the reader's limits and [CMYK profile](#cmyk-image-profiles).
For a known malformed bilevel image with a zero FE92 length, the separate
`recoverBilevelImage` method accepts only a complete header, one exact
uncompressed raster field and a separate terminator. Use a fresh stream.
No document reader enables this recovery automatically. See the
[verified recovery case](rafptor-comparison.md#reader-changes).

## Supply an AFP resource library

Select trusted files explicitly. The library stores immutable fields
and can be reused with several jobs. Each reader resolves resources
in a fresh document context. Close resource streams after loading.
A name in an AFP file cannot trigger a file or network lookup.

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

| Resource | What to provide |
| --- | --- |
| AFP groups and named resources | Complete groups or envelopes. External files must contain resources only. |
| Form maps, overlays and page segments | Standalone objects or named envelopes. Use the wrapper name for lookup. An explicit inner end name must match the inner begin name or a supported wildcard. |
| FOCA raster fonts | Pass `AfpResourceLibrary.read(fontSet, codePage, codedFont)` with caller-owned streams. The coded font is optional for direct character-set and code-page mappings. |
| TrueType and OpenType | Supply approved files through [FontLibrary](#supply-fonts-and-select-a-language). |

The reader indexes bare FOCA objects by the eight-byte name in BFN,
BCP or BCF. Files may arrive in any order. An environment-only overlay
adds no marks. Loading checks structure. Duplicate names, invalid
mappings and missing references can still fail when a reader applies
the library or renders a page.

## CMYK image profiles

On the JVM, call `new AfpPageReader().withCmykProfile(profileBytes)`
with a trusted CMYK device profile of at most 16 MiB. The Java color
management system produces an sRGB preview of supported tiled CMYK JPEG
data, including inline images, named images and overlay content. The
[press exporters](production-pdf.md#which-separations-survive) use the
original decoded CMYK channels. An explicit source profile must match
the output profile byte for byte.

In the browser, expand **External AFP resources**, select the CMYK
input profile, then open the AFP file. The API equivalent is
`openAfp(file, {cmykProfile: profileFile})`. The profile applies to
that document. Both browser runtimes use a local WebAssembly converter.

Invalid profiles fail explicitly. Without a profile both platforms use
a device CMYK approximation. This option affects IOCA image bands only.
GOCA colors, text colors and the PDF/A output intent are separate.
Embedded AFP color management resources are outside this profile.
See the [browser and JVM comparisons](browser-rendering.md#cmyk-conversion-and-jvm-comparison).

## Fonts and text

Start with the font name, code page and writing direction used by the
producer. Use the Java desktop engine for the default configuration.
The native shaping and color options below are optional.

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

Embedded mappings take precedence. The external index matches full names,
including localized Unicode names. Use `ZHS` for simplified Chinese forms
when the font supports them. These tags select glyph variants. They do
not translate text. See the [font reference](foca-resource-architecture.md).

### Shape complex Unicode text with HarfBuzz

Use HarfBuzz for Unicode Complex Text (UCT) when a run needs
language-aware substitutions, mark positioning, ligatures or vertical
layout. Install HarfBuzz 7 or later and add JNA directly to the
consuming application.

```xml
<dependency>
  <groupId>net.java.dev.jna</groupId>
  <artifactId>jna</artifactId>
  <version>5.17.0</version>
</dependency>
```

On Ubuntu, install `libharfbuzz0b` matching the JVM architecture. On
Java 25 with a classpath application, authorize native access with
`--enable-native-access=ALL-UNNAMED` only if you trust every component
on that classpath.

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

Use `withHarfBuzz()` for standard defaults. Pass `Map.of("kern", 0)`
to disable kerning. Tags are four printable ASCII characters. Each
setting applies to the whole shaped run. An unavailable engine causes
an `IOException` on the first shaped run. A single font must cover
each complete grapheme.

Only UCT with glyph processing uses the feature map. Explicit Glyph
Layout Control (GLC) glyphs keep the positions supplied by the
producer. Transparent Data (TRN) retains AFP placement and spacing.
For reproducible output record the HarfBuzz, font and JDK versions
alongside the reader configuration.

### Select variable axes and color palettes

Both settings enable native rendering. For example, choose a heavier,
narrower instance and the first color palette.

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

- Axis values use the font's design units. `wght` controls weight,
  `wdth` controls width and `opsz` selects optical size when present.
  HarfBuzz ignores absent axes and clamps values to the supported range.
  Each call replaces the axis map on the returned reader.
- Palette numbering starts at zero, the default. Choose another only
  when all affected fonts support it. Missing entries fail during rendering.
- The same UCT instance supplies substitutions, offsets, advances and
  outlines. TRN uses instance advances while retaining AFP spacing.
  GLC preserves supplied IDs and positions.

### Advanced color glyphs

Use `withHarfBuzz()` and the optional JNA dependency above. On Ubuntu,
install the system libraries for the full color profile.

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

The reader checks COLR v1, SVG and bitmap strikes before layered or
monochrome outlines. SVG output embeds regenerated artwork as separate
SVG images. Linear and radial gradients remain gradients. Sweep gradients
use 720 sectors. Blend modes require CSS compositing. Unsupported
operators or oversized vectors can lead to PNG output. Java2D uses a
six-pixels-per-point snapshot for advanced paints. Bitmap strikes retain
their original pixels before placement.

The static OpenType SVG profile supports local styles, palette variables
such as `var(--color0, red)`, masks, patterns, markers, filter primitives
and embedded PNG or JPEG data. Support depends on librsvg. Scripts,
external resources, animation, text, foreign objects, embedded SVG images,
CSS imports and escapes are disabled.

Use current native libraries and isolate unfamiliar fonts. A missing
library, unsafe SVG element, invalid image or excessive dimensions can
stop rendering. See [format limits](foca-resource-architecture.md#advanced-color-glyphs).

## Compatibility

Before relying on a new document family, compare representative pages
with the producer's output. This section covers the JVM reader. Use the
[compatibility matrix](compatibility.md#input-and-inspection) for browser
differences, output targets and verification results.

| Input | Supported behavior | Boundary |
| --- | --- | --- |
| MO:DCA | Framing, structural events, page groups, print-file resources and selected legacy form maps | [One-up sheet plans](production-sheets.md) are optional. No printer finishing. |
| PTOCA | Positioning, rules, orthogonal axes and selected TRN, UCT and GLC controls | No arbitrary printer control emulation |
| FOCA | [Fixed single-byte and double-byte codes](foca-resource-architecture.md#code-widths-and-unicode-mappings), raster strikes and selected Type 1 outlines | Each TRN must carry whole codes. [Shifted mixed text](browser-rendering.md#mixed-foca-text) requires explicit browser font pairs. |
| TrueType and OpenType | Embedded or supplied fonts, collections, links, vertical metrics and optional native shaping | [Features depend on the font](foca-resource-architecture.md) |
| Images | Selected IOCA objects, named images, JPEG containers and [tiled CMYK](external-afp-corpus.md#tile-assembly-and-color-checks) | Uniform tile resolution and full coverage. Position mapping rejects oversized images. |
| Overlays | External or inline definitions, distinct wrapper and object names, orthogonal rotation | Mappings are page-local |
| Page segments | Inline and external BPS/EPS, optional MPS, signed IPS offsets on pages and overlays | Zero object offsets, no IPS triplets or IOB page segments |
| GOCA | Lines, curves, boxes, markers, text, images, patterned areas and gradients | [Graphics coverage](#graphics-coverage) depends on the mapping and device |
| BCOCA | [Data Matrix, QR, PDF417 and Code 128](production-sheets.md#barcode-profile) | Selected encodings, orthogonal rotation, no automatic quiet zone |
| Print exchange | [PCL 5e](production.md), [PWG Raster and IPP](production-ipp.md), experimental [PDF/X-4 and PDF/VT-1](production-pdf.md) | JVM only. Confirm the device, profile and document boundaries. |
| Output | SVG, Java2D, page inspection and experimental [PDF and PDF/A-2b](pdf.md) | Outlined and rasterized glyphs cannot be selected as text. |

### Graphics coverage

GOCA object areas support position and trim, scale to fit (default),
center and trim, and asymmetric scale to fill. Origin offsets, axis
rotation and clipping compose with page segment or overlay placement.
A legacy zero mapping is accepted for exact-size windows. Both axes
must use the same GPS resolution. The ten-inch and ten-centimetre bases
are supported.

- Text uses the configured device font on the JVM and the IBM500 preview
  font in the browser. The JVM can also use resolved local `FontResource`
  entries. Unknown character sets fail. Java assumes a 0.6 em advance
  unless a cell size is specified.
- Bilevel images use a transparent background and one padded row per
  GIMD. Dotted and hatch fills use an eight-pixel tile with preview
  spacing. Custom patterns require a single bilevel image covering the
  tile. Nested artwork and full-color pattern definitions are unsupported.
- Linear and concentric point-to-ellipse radial gradients accept either
  8-bit RGB or 8-bit CMYK components throughout. Interior offsets must
  increase strictly between the endpoints. Both ends must specify the same
  pad, repeat or reflect mode. Two moving circles, hard stops and
  palette-based spot colors are unsupported.
- The [Document Core bridge](document-jobs.md#capability-and-budget-semantics)
  used for PDF requires opaque gradients with pad extension at both ends.
  Repeating gradients and tiled path patterns can display in a native
  preview and still fail export.
- The preview approximates device CMYK, assuming black default ink and
  white medium. [Press output](production-pdf.md#which-separations-survive)
  retains the original process components for supported marks and stops.
  Attribute changes within area boundaries and complex resource mappings
  are restricted.

See [external graphics checks](external-afp-corpus.md#large-graphics-checks)
for the scope of each comparison.

## Troubleshooting

| Symptom | First check |
| --- | --- |
| Invalid structure | Identify the last complete field. Verify field lengths, nesting and whether the file is a resource on its own. |
| Missing font | Record the resource identifier and supply the matching font or FOCA pair. |
| Unexpected glyph or line break | Compare the font revision, code page, language, metrics and direction with the producing system. |
| Empty or clipped output | Verify coordinates, viewport and page count. Test the synthetic sample first. |
| Wrong line thickness | Check the producer's [GOCA normal width](#goca-device-width). |
| Resource limit exceeded | Check decoded dimensions and repeated placements before raising a limit. |

### Limits and memory

| Scope | Default limit |
| --- | --- |
| One read | 100 million raster pixels, 64 million encoded bytes and one million outline segments, including repeated placements |
| One AFP resource library | 64 streams, 100,000 fields and 32 million encoded bytes including synthesized group envelopes |
| One Java2D photo cache | 256 decoded JPEGs and 16 million pixels in total |

These budgets apply to input processing. Check the [separate raster surface limits](document-core.md#high-resolution-replay)
before selecting a resolution and strip height.

For trusted jobs with many outlines,
`new DocumentLimits(100_000_000L, 64_000_000L, 8_000_000)` increases
only the outline budget. These bounds do not cap JVM heap or CPU time.
[Isolate unknown inputs](../SECURITY.md#processing-untrusted-files).

For repeated photographs, share one `Java2DRenderer.PhotoCache` across
renderers within a document. `RasterRenderSession` already does this.
Without an explicit interpolation hint, the renderer filters strongly
reduced JPEGs in successive half-size steps. The cache keeps one
resolution per photograph and decodes the original again when needed.

### GOCA device width

For Apache FOP's default 2.5 line width correction, use
`reader.read(input, renderer, library, 0.4)` with an `AfpPageReader`
and an `AfpResourceLibrary` (`EMPTY` if unused). The fourth argument
sets the fallback in points. A positive normal width in the descriptor
wins. The three-argument overload uses one graphics unit. Choose the
profile from the producer settings. Line multipliers alone do not
identify a producer.
