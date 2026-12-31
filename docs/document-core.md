# Shared Document Core

[Documentation](README.md) · [Document jobs](document-jobs.md) · [Document Core repository](https://github.com/carstenartur/document-core)

The development build of AFP uses the MIT-licensed Document Core libraries.
AFP owns print stream parsing, resource lookup and native operations such as
[reprinting a recipient](native-afp.md). [JavaPostScript](https://github.com/carstenartur/JavaPostScript)
owns program execution. Both use the same portable page and job interfaces.
Each product can be built from its own checkout.

## Building the consumers

Use JDK 25 for AFP and JavaPostScript. Document Core targets Java 21.
For AFP alone, the [quick start](user-guide.md) builds the thin AFP JAR
and resolves its dependencies with Maven. For a combined application,
build both current consumers and keep one version of each common module
on the runtime class path. See the [two-input example](document-jobs.md#compare-afp-and-postscript).

Maven obtains the shared artifacts from the [public Maven branch](https://github.com/carstenartur/document-core/tree/maven).
When consuming the modules directly, configure the repository and import
the matching bill of materials (BOM) in your project's POM. Merge these
elements with any existing repository and dependency management sections.

```xml
<repositories>
  <repository>
    <id>document-core-releases</id>
    <url>https://raw.githubusercontent.com/carstenartur/document-core/maven/</url>
    <releases><checksumPolicy>fail</checksumPolicy></releases>
    <snapshots><enabled>false</enabled></snapshots>
  </repository>
</repositories>
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.github.carstenartur</groupId>
      <artifactId>document-bom</artifactId>
      <version>0.1.0-alpha.3</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
<dependencies>
  <dependency>
    <groupId>io.github.carstenartur</groupId>
    <artifactId>document-core</artifactId>
  </dependency>
  <dependency>
    <groupId>io.github.carstenartur</groupId>
    <artifactId>document-svg</artifactId>
  </dependency>
</dependencies>
```


The BOM manages versions. Declare the actual dependencies separately.
The example selects a custom page source and an SVG target. An application
that only calls AFP can declare [the AFP dependency](user-guide.md#embed-the-library)
and use the shared modules brought in transitively. Declare optional
outputs explicitly as needed.

The tagged [AFP 0.1.0-alpha.3](releases/0.1.0-alpha.3.md) includes its own
core classes. Keep that download separate from applications using the
modular libraries. Check the build revision and the contents of the JAR
before replacing an existing installation. See the [migration guide](https://github.com/carstenartur/document-core/blob/main/MIGRATION.md).

## Select shared modules

| Task | Artifact | Responsibility of the application |
| --- | --- | --- |
| Supply a source or target | `document-core` | Page replay, logical structure, limits and [provider interfaces](document-jobs.md#select-document-plugins) |
| Render strips or decode portable image data | `document-render` | The application supplies host-specific callbacks |
| Analyze and compare jobs | `document-analysis` | Provide raster services when needed and review resource substitutions |
| Output PDF, SVG or XSL-FO | `document-pdf`, `document-svg`, `document-fo` | Select a target for each output. The [optional PDF input](document-jobs.md#additional-channels) uses PDFBox separately. |
| Use Java2D, ICC or shared ImageIO support | `document-desktop` | Requires desktop Java. The [AFP plugin](imageio.md) registers the format. |
| Plan physical sheets | `document-print` | Apply media and duplex rules independently of the visible marks |
| Produce printer data | `document-pcl` and `document-pwg` | Encode PCL 5e or PWG Raster. A [printer submission](production-ipp.md) requires an explicit operation through `document-ipp`. |

For the current package names and upgrade notes see the
[developer guide](developer-guide.md#build-with-javapostscript).
The [browser viewer](browser-rendering.md) builds its supported functions
ahead of time. Java service discovery happens only in a JVM host.

## High-resolution replay

Use `RasterPage.renderBands(page,4960,7015,128,sink)` on an immutable,
repeatable page. The sink receives the first output row, the number of valid
rows and a borrowed ARGB array. Consume it synchronously. Discard partial
output after an exception. Each strip replays the page with a translated
viewport. Choose the surface size for the API that consumes it.

| API | Maximum width × height | Pixels per page | Pixels per strip |
| --- | --- | ---: | ---: |
| [`RasterPage.render`](https://github.com/carstenartur/document-core/blob/main/document-render/src/main/java/io/github/carstenartur/document/raster/RasterPage.java) | 16,384 × 16,384 | 4,000,000 | Full page |
| `RasterPage.renderBands` and [`RasterTarget`](https://github.com/carstenartur/document-core/blob/main/document-render/src/main/java/io/github/carstenartur/document/raster/RasterTarget.java) | 16,384 × 32,768 | 100,000,000 | 4,000,000 |
| [`RasterExport`](https://github.com/carstenartur/document-core/blob/main/document-pdf/src/main/java/io/github/carstenartur/document/pdf/RasterExport.java) and [browser bands and files](browser-rendering.md#raster-output) | 16,384 × 16,384 | 64,000,000 | 4,000,000 |

All limits apply together. A strip may contain at most 16,384 rows. For
example, at 4,960 pixels wide, 806 rows fit and 807 exceed the pixel budget.
A [job budget](document-jobs.md#memory-accounting) may be tighter.

For very narrow pages taller than 16,384 pixels, `RasterTarget` can choose
too many rows with the default byte budget. Set `DocumentJob.Limits.bandBytes`
for the output width to at most `min(16_000_000, 4L * width * 16_384)`
and allow at least one full row. For example, a 1 × 32,768 page fails with
the default budget and succeeds in two strips with 65,536 bytes. For mixed
page widths the budget must also fit a row of the widest page.

The 4×4 sample mask uses two bytes per pixel for strokes. Clip masks have a
separate 32 MB budget. Text and JPEG host callbacks are available through
`rgbaBand`. Embedded resources, host buffers and output retained by the
consumer add to working memory.

For direct file output instantiate `io.github.carstenartur.document.pdf.RasterExport`
with width, height and strip height, then call `png(page,output)` or
`pdf(page,output)`. Pass JPEG and text callbacks to the five-argument
constructor for pages needing host resources. RGB rows are compressed as one
zlib stream. PNG uses multiple IDAT chunks. The single-image PDF uses an
indirect length so that the writer needs no image-sized buffer or seek.
Use PdfDocument for vector PDF and PDF/A. See [600 dpi verification](raster-600.md).
