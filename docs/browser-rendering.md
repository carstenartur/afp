# Local AFP preview with TeaVM

Build a static viewer from the repository root with JDK 25, Maven, Python 3 and Bash.

```sh
bash tools/teavm/build.sh
python3 -m http.server 8080 --bind 127.0.0.1 --directory target/viewer
```

Open [the viewer](http://127.0.0.1:8080/) and select a file. The server delivers static assets only. The worker reads a local Blob in 256 KiB windows and validates the whole field sequence with the ANTLR grammar. The first page appears after indexing. Previous, Next and Go load a single page from its byte range. Closing or replacing a document terminates the worker and releases the font faces.

## Supported preview profile

| Input | Browser behavior |
| --- | --- |
| Embedded single-face TrueType or OpenType | Shared BRS, BOC and MDR parsing. The worker measures with OffscreenCanvas. The browser shapes SVG text with the matching FontFace. |
| Unicode | UTF-16BE TRN for mapped fonts and horizontal UCT with automatic, LTR or RTL direction. Compatible UCT controls are joined across PTX fields. |
| Legacy text | Diagnostic IBM500, 10 pt monospace, six-point advance. Original FOCA font metrics are unavailable. |
| Images | Inline and print-file IOCA resources with row-aligned bilevel, gray or RGB samples. IOB placement uses the same geometry as the JVM. |
| Navigation | Structural validation at open, semantic rendering on demand. A selected page can still fail after indexing. |

Compressed images, collections, linked fonts, rotated MDR resources, explicit glyph chains, alternate UCT positions and full JVM shaping options are outside this preview. Browser shaping and fallback vary across platforms. The returned SVG depends on the loaded fonts until close. It is not a standalone export.

Limits are less than 2 GiB per file, four million fields, 100,000 pages, 64 nested groups, 16 MiB per page and 256 KiB of PTX per page. Shared resources allow 64 fonts, 32 million encoded bytes and eight million image pixels. A page allows four million image pixels and 12 million encoded image bytes. Font loading requires a readable OS/2 embedding policy permitting preview. Rights flags are a technical check only. Verify permission to use the document and its fonts.

## Test and package

Run `python3 tools/teavm/test_browser.py` with Playwright, Chrome and an installed DejaVu Sans. Set CHROME_BIN for a nonstandard executable. The test compares JVM and browser SVG, validates field errors, exercises direct page selection, decodes PNG pixels and loads Arabic text split across PTX fields. Java preview sources compile with java.base and the JVM reference adds jdk.charsets.

Run `python3 tools/teavm/check_pack.py` after building. It executes npm pack locally and checks every member of the resulting archive against the allowlist and build inputs. The [ES module API](../tools/teavm/npm/README.md) includes TypeScript declarations. The sample UI stays outside the package.

The proposed name is `@carstenhammer/afp` and the initial tag is `alpha`. Before release confirm scope ownership, registry availability, version and provenance. Rebuild from a clean checkout, check the exact archive, review the [notices](provenance.md#browser-distribution) and configure trusted publishing for the intended repository. No workflow publishes credentials or packages.
