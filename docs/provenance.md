# Implementation provenance and validation

[Documentation](README.md) · [Compatibility evidence](external-afp-corpus.md) · [Distribution](publication.md)

## How this project was developed

AFP is an independent clean-room implementation developed with AI assistance from publicly available descriptions of the AFP format. The project implements the documented behavior in Java. The term clean-room describes the independent implementation approach. It is not a claim of a formally audited two-team process.

We compared the reader with output files from AFP generation software, including Apache FOP, and with purpose-built positive and negative test files. FOP implementation details were also consulted to understand the structure of its generated resource triplets. Apache FontBox is an explicit dependency for Type 1 outlines. The Java runtime supplies physical font loading and text layout.

## Reference map

| Reference | Implementation use |
| --- | --- |
| [MO:DCA Reference, edition 10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf) | Structured fields, page and object nesting |
| [MO:DCA Reference, edition 09](https://afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-09.pdf) | Resource links, vertical metrics and object identifiers |
| [FOCA Reference, edition 06](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/foca-reference-06.pdf) | Code pages, font indices, outlines and raster strikes |
| [PTOCA Reference, edition 03](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ptoca-reference-03.pdf) | Positions, text axes, glyph layout and Unicode controls |
| [OpenType GSUB](https://learn.microsoft.com/en-us/typography/opentype/spec/gsub) | Font substitutions and contextual lookup behavior |
| [PPML 3.0 functional specification](https://ppml.pages.dev/specs/PPML_v30_20100511.pdf) | Document structure, local resources, object placement and the [implemented profile](ppml.md#supported-print-profile) |
| [PPML 3.0 packaging specification](https://ppml.pages.dev/specs/PPML_v30_PKGING_20100510.pdf) | ZIP packaging and file references |

The [AFP gallery generator](../tools/teavm/samples.py) and the
[PPML sample generator](../tools/teavm/PpmlSample.java) create fictional jobs
from original artwork at build time. The latter uses Java2D for the raster
artwork and the project's PPML writer for the package. It embeds no font
programs. The [independent layout test](ppml.md#reproduce-the-checks)
generates a different ZIP in Python. Its optional CC0 JPEG stays outside
the repository and the distributed examples.

## Structured fields and metadata

The [field inspector](field-inspection.md) uses the identifiers from Table 53 of the
MO:DCA Reference, edition 10. The same edition describes extensions and padding
on pp. 24–25, print files on p. 76, NOP placement on p. 299 and logical tags
on pp. 342–343. The [index notes](metadata-tags.md) list the triplets used.
The [InfoPrint XT profile](nop-profiles.md) implements the record layout in
[RICOH G550-1339-07, pp. 92–95](https://help.ricohsoftware.com/swinfocenter/infoprint-xt/en-us/pdfs/G550-1339-07.pdf#page=94).
The tests construct their own records. No vendor implementation, manual,
customer profile or external document is bundled with this feature.

## What has been checked

Synthetic streams isolate byte-level invariants, truncation and invalid ordering. The [interoperability workflow](../.github/workflows/fop-interoperability.yml) generates AFP and reference material with independent tools. Some tests modify a generated stream to exercise controls the producer did not emit. Other tests rely on installed fonts and constructed resource envelopes. These cases are identified separately from independent output in the [corpus record](external-afp-corpus.md).

The [Rafptor comparison](rafptor-comparison.md) uses published audit counts
and byte-verified upstream inputs. The offline checker reads caller-supplied
files. The [visual checks](visual-fidelity.md) add original layouts and
pixel comparisons. The [Docling adapter](../tools/docling/README.md) uses
separately installed docling-core and Pillow packages. Its synthetic tests
generate their own inputs. The adapter and its dependencies are outside
the Java JAR, npm tarball and browser demo.

Neither fixture agreement nor a green CI run establishes general conformance, pixel equality on arbitrary printers or compatibility with every resource library.

## Rights and contributions

The MIT license covers original project code. Dependencies, specification documents, input fonts and third-party samples retain their own terms. Keep specifications and font programs out of commits. Record source, edition, license and redistribution authority for any proposed external fixture. Prefer a generator plus expected assertions. Do not copy code from historical or incompatible implementations. Disclose material use of AI and explain how results were checked.

## Optional native dependencies

The optional UCT adapter calls the installed [HarfBuzz](https://github.com/harfbuzz/harfbuzz/blob/main/COPYING) library through JNA. The project selects the Apache License 2.0 option offered in JNA 5.17.0's META-INF/LICENSE. HarfBuzz distributes its own copyright and permission notices. The AFP JAR does not bundle JNA, system HarfBuzz, test fonts or reference documents. A distributor assembling a runtime must preserve the notices and check the terms of the exact binaries supplied. The project MIT notice applies to original AFP code.

Advanced color glyphs also use the system [Cairo](https://www.cairographics.org/) and [librsvg](https://gnome.pages.gitlab.gnome.org/librsvg/) libraries through JNA. Neither library is bundled in the project JAR. The synthetic SVG, PNG and COLR test cases are generated from source with FontTools. CI installs Noto Color Emoji separately. Check the notices of the specific system packages before redistributing a runtime image.

## Browser distribution

The source license stays MIT. The npm tarball includes generated JavaScript with runtime code under additional licenses. Retain the MIT license, [NOTICE](../tools/teavm/npm/NOTICE), [Apache 2.0](../tools/teavm/npm/licenses/Apache-2.0.txt), [Unicode-3.0](../tools/teavm/npm/licenses/Unicode.txt) and [BSD 3-Clause](../tools/teavm/npm/licenses/ANTLR.txt) when redistributing it. The archive also contains licenses/FreeType.txt with FreeType and WASI runtime notices.

- [TeaVM 0.14.1](https://github.com/konsoletyper/teavm/tree/0.14.1) supplies the runtime and class library. The package reproduces its [upstream notice](https://github.com/konsoletyper/teavm/blob/0.14.1/NOTICE).
- [ANTLR 4.13.2](https://github.com/antlr/antlr4/blob/4.13.2/LICENSE.txt) supplies the parser runtime. Its license includes the copyright, redistribution conditions and disclaimer.
- The direction module derives first-strong ranges from Python unicodedata and records the Unicode version in the generated file. The distribution includes the [Unicode license](https://www.unicode.org/license.txt). The decoder uses the browser JPEG implementation. Pillow and FontTools generate local test inputs only.
- Portions of this software are copyright © 2025 The FreeType Project (www.freetype.org). All rights reserved. [The build](../tools/teavm/fonts.sh) verifies the FreeType 2.14.1 source archive by SHA-256 and uses the FreeType License option. It selects a subset of drivers, disables compressed containers and converts validator failures to WebAssembly traps. Zig 0.14.1 supplies the WASI runtime. The worker denies filesystem imports. Font binaries for tests come from system packages or are generated at test time.
- The [current ICC build](../tools/teavm/icc.sh) compiles the MIT-licensed Little CMS 2.20 core into `icc.wasm` and generates `licenses/LittleCMS.txt`. The [third alpha](releases/0.1.0-alpha.3.md) includes both files in the npm package and viewer demo. Inspect the notice shipped with the exact archive you distribute.
- The package contains no input documents, font binaries, specifications, JVM JARs, native libraries or test fixtures. The system browser supplies text shaping. Font data stays local to the open document and is never added to the package.

Review the resolved dependencies and notices again on upgrades. The source copyright notice identifies the project rights claim. It cannot establish authorship, rights assignments or copyright protection for every AI-assisted contribution.
