# Local AFP preview with TeaVM

Build a static viewer from the repository root with JDK 25, Maven, Python 3 and Bash.

```sh
bash tools/teavm/build.sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory target/viewer
```

Open [the viewer](http://127.0.0.1:8080/) and select an AFP file. HTTP is needed for module workers. The server delivers static assets only. File bytes move to a dedicated worker and stay in the browser. Opening another file or pressing Cancel terminates the worker. A late parse error discards previously displayed pages.

## What to expect

This is a diagnostic text and rule preview. It maps all local font IDs to 10 pt monospace, IBM500 and six points of advance. Character shapes and line lengths can differ from a printer. Explicit positions, relative moves, space increments, orthogonal text axes and rule placement share the JVM implementation. The viewer rejects embedded resources, image objects, unsupported fields, nonzero field flags and unsupported shaping controls. Use the full Java renderer for font resolution, images and complex text.

The worker accepts up to 16 MiB, 512 pages and 16 million SVG characters. PreviewReader limits nesting to 64 page groups, fields to 250,000 and PTX input to 256 KiB per page. The viewer retains displayed SVG blobs until cancellation or replacement. The preview is experimental and has no published npm package.

## How to verify

The [build script](../tools/teavm/build.sh) compiles the preview source graph for Java 21 with only java.base visible among JDK modules. It then builds an ES module with TeaVM 0.14.1. The JDK reference runner adds jdk.charsets for IBM500. Neither path requires java.desktop. PreviewReader uses the same ANTLR grammar, PageEnvironment, PtxStream, TextPlacement, PageModel and SvgWriter as the Java pipeline. The JVM SvgRenderer supplies an ImageIO PNG encoder. Preview rejects raster marks.

After building, run `python3 tools/teavm/test_browser.py` with Python Playwright and Chrome installed. Set CHROME_BIN if Chrome is outside PATH. The test compares two rendered SVG blobs against JVM output, decodes the images in Chrome, checks painted pixels and exercises invalid field order, truncation and recovery. The Java suite separately compares preview marks with AfpPageReader using matching metrics.

## Earlier framing experiment

A [TeaVM](https://teavm.org/) 0.14.1 ES module running under Node 24 read two FOP fixtures through the real StructuredField reader. It counted two Begin Page fields in the basic file and one in the TrueType file. A single 0x5A byte raised “Truncated field header”. The minified framing module measured 15,072 bytes (5,811 gzip) in the Java 21 bytecode experiment. These figures exclude semantic validation, resource resolution, fonts and rendering. A Uint8Array cursor implements readNBytes explicitly for this runtime.

The full AfpPageReader to SvgRenderer entry point produced 63 distinct compiler error lines with the same toolchain. Reachable dependencies include AWT, Bidi, native loading and missing JDK APIs. Changing the packaging to npm or targeting WebAssembly alone does not supply these dependencies. No browser performance or visual parity claim follows from the Node test.

## Repeat the earlier experiment

The [probe sources](../tools/teavm) are outside the Maven source roots. Use a Unix shell from the repository root with the project JDK and Maven. Compiler output and diagnostics can vary with JDK and bytecode version.

```sh
mvn compile dependency:build-classpath -Dmdep.outputFile=target/afp.cp
mvn -f tools/teavm/pom.xml dependency:build-classpath -Dmdep.outputFile="$PWD/target/tea.cp"
cp="target/classes:$(cat target/afp.cp):$(cat target/tea.cp)"
javac -cp "$cp" -d target tools/teavm/*.java
java -cp "target:$cp" org.teavm.cli.TeaVMRunner --js-module-type es2015 -m -d target -f probe.mjs Probe
node --input-type=module -e 'import {pages} from "./target/probe.mjs"; import fs from "node:fs"; console.log(pages(fs.readFileSync(process.argv[1])))' example.afp
# Expected to report unsupported dependencies
java -cp "target:$cp" org.teavm.cli.TeaVMRunner --js-module-type es2015 -m -d target -f render.mjs Render
```

Replace example.afp with a local input. A count is not evidence of valid page nesting.

## Gate an npm release on browser tests

1. Extend cross-runtime tests to additional documents, descriptors and font resources.
2. Add backpressure and windowed page display for large documents.
3. Render through SVG or Canvas. Supply compatible image decoders, bidirectional layout and a browser shaping backend such as HarfBuzz compiled to WebAssembly. Preserve font selection and embedded resources.
4. Compare page geometry, glyph positions, pixels, peak memory and first-page latency against the JVM on the same fixtures in Chromium, Firefox and WebKit before publishing a viewer.
