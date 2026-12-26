# AFP in the browser

For a viewer today, run the Java renderer in a bounded worker on the server and serve one standalone SVG per page. This requires permission to send the document to that server. For offline or confidential local viewing, keep the bytes on the device and plan a separate browser backend.

## What compiled

A [TeaVM](https://teavm.org/) 0.14.1 ES module running under Node 24 read two FOP fixtures through the real StructuredField reader. It counted two Begin Page fields in the basic file and one in the TrueType file. A single 0x5A byte raised “Truncated field header”. The minified framing module measured 15,072 bytes (5,811 gzip) in the Java 21 bytecode experiment. These figures exclude semantic validation, resource resolution, fonts and rendering. A Uint8Array cursor implements readNBytes explicitly for this runtime.

The full AfpPageReader to SvgRenderer entry point produced 63 distinct compiler error lines with the same toolchain. Reachable dependencies include AWT, Bidi, native loading and missing JDK APIs. Changing the packaging to npm or targeting WebAssembly alone does not supply these dependencies. No browser performance or visual parity claim follows from the Node test.

## Repeat the experiment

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

1. Isolate framing and semantic checks from desktop and native dependencies. Compare diagnostics and page boundaries for valid and malformed documents.
2. Transfer a Uint8Array to a Web Worker. Emit one page of backend-neutral paths, images, clips and transforms at a time with cancellation and memory limits.
3. Render through SVG or Canvas. Supply compatible image decoders, bidirectional layout and a browser shaping backend such as HarfBuzz compiled to WebAssembly. Preserve font selection and embedded resources.
4. Compare page geometry, glyph positions, pixels, peak memory and first-page latency against the JVM on the same fixtures in Chromium, Firefox and WebKit before publishing a viewer.
