# User guide

[Home](../README.md) · [Developer guide](developer-guide.md) · [Font reference](foca-resource-architecture.md)

## Run the sample

Use a JDK 25 installation with the desktop module and Maven 3.9 or later. A graphical session is unnecessary. Check that `mvn -version` and `java -version` select the same JDK. Run the [quick start](../README.md#render-your-first-page) from a checkout. The sample constructs its input in memory.

On Windows PowerShell, from the repository root, use the platform classpath separator.

```powershell
mvn -B verify dependency:build-classpath "-DincludeScope=runtime" "-Dmdep.outputFile=target/classpath.txt"
$dependencies = (Get-Content -Raw target/classpath.txt).Trim()
java -cp "target/classes;$dependencies" examples/RenderAfp.java
```

For a real stream, append its path to the Java command. For example, on Linux or macOS run

```sh
java -Djava.awt.headless=true -cp "target/classes:$(cat target/classpath.txt)" examples/RenderAfp.java "/data/job.afp"
```

The example writes one SVG per page, starting at 1. Treat the directory as incomplete if the program exits with an error. For all-or-nothing publication, render into a temporary directory and publish it only after the reader returns successfully. Output may contain document text and images. Protect it like the input.

## Embed the library

Run `mvn install` in this checkout, then add the following dependency to the consuming application's POM. This is a local snapshot. Record the source commit when reproducing a result.

```xml
<dependency>
  <groupId>io.github.carstenartur</groupId>
  <artifactId>afp</artifactId>
  <version>0.1.0-SNAPSHOT</version>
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

### Render or transform

The [complete example](../examples/RenderAfp.java) shows stream ownership and one writer per SVG. For Java2D, pass a `Java2DRenderer` constructed with your graphics context. One point is 1/72 inch. Scale by `dpi / 72.0` for raster output and dispose your graphics context. Rotate resolved content with `page.rotated(degrees, pivotX, pivotY)`. Positive angles are clockwise and the viewport stays fixed.

## Compatibility

| Input | Supported behavior | Boundary |
| --- | --- | --- |
| MO:DCA | Framing, structural events, page groups, selected environments and print-file resources | No blanket interchange-set conformance |
| PTOCA | Positioning, rules, orthogonal axes, selected TRN, UCT and GLC controls | No arbitrary printer control emulation |
| FOCA | Single-byte code pages, raster strikes, selected Type 1 outlines | No general double-byte FOCA support |
| TrueType and OpenType | Embedded or supplied fonts, collections, direct links, vertical metrics and selected GSUB features | Font-specific features vary. See [details](foca-resource-architecture.md) |
| Images | Selected IOCA objects and image resources | Unsupported compression and placement can fail |
| Output | SVG, Java2D and page inspection | Glyph outlines and raster masks are not selectable text. No PDF writer |

## Troubleshooting

| Symptom | Action |
| --- | --- |
| Missing font | Record the resource identifier. Supply the matching font or FOCA pair and check the mapping. |
| Invalid structure | Identify the last complete field using the framing API. Check field lengths and nesting before editing data. |
| Unexpected glyph or line break | Compare the font revision, code page, language, metrics, and direction with the producing system. |
| Resource limit exceeded | Check decoded dimensions and repeated placements. Raise limits only after inspecting a trusted job. |
| Empty or clipped output | Verify coordinates, viewport and page count. Test the synthetic sample first. |

The default per-read budget covers 100 million raster pixels and 64 million encoded bytes. Additional limits apply to outlines, chains and shaping. These bounds do not cap JVM heap or CPU time. Isolate processing of unknown files. See [security guidance](../SECURITY.md).
