# AFP interoperability with the Rafptor corpus

The [Rafptor conversion report](https://github.com/aiskool/rafptor/blob/5054d9338b8f327da57cd67466dc7b92c90b0522/docs/corpus-conversion-report.md)
lists 34 inputs. We compared our Java reader with the
[published per-file audits](https://github.com/aiskool/rafptor/tree/5054d9338b8f327da57cd67466dc7b92c90b0522/docs/audit-results)
at the same revision. We did not execute Rafptor or import its source, tests, reports or binary files.
The comparison uses field counts and source pages. PDF pages and extracted text are separate measurements.

## Source and use decisions

For this evaluation, we matched the Git blob and length of each admitted file
against the original project and calculated SHA-256 on the upstream bytes.
The [manifest](../tools/compatibility/rafptor.tsv) lists all 20 exact URLs, byte
lengths, digests and expected counts. These inputs were used transiently with
no uploaded files or renderings. No external binary was added to the MIT test suite.
The project's [external data rules](external-afp-corpus.md#fixture-admission-policy)
apply. This review does not grant rights to redistribute embedded fonts,
documents or third-party assets.

| Source | Files | Scope of evaluation |
| --- | ---: | --- |
| [afplib](https://github.com/yan74/afplib/blob/770eec9e745199cee5c69fddfaae595defa9e59f/LICENSE.md) | 12 | Apache-2.0 sample and test data. Evaluate the original files only, including the two external font resources. No font extraction for reuse. |
| [Apache FOP](https://github.com/apache/xmlgraphics-fop/blob/4029fff9b470f11e8b7b9ee3dedb28888bf261f8/LICENSE) | 7 | Apache-2.0 test resources. The [NOTICE](https://github.com/apache/xmlgraphics-fop/blob/4029fff9b470f11e8b7b9ee3dedb28888bf261f8/NOTICE) belongs to that distribution. |
| [Parse-AFP](https://github.com/audreyt/parse-afp/tree/591fe04f209a2c3bb8a367e4f856043a443b9373) | 1 | The [manifest](https://github.com/audreyt/parse-afp/blob/591fe04f209a2c3bb8a367e4f856043a443b9373/MANIFEST) lists `t/in.afp`. The [release](https://metacpan.org/release/AUDREYT/Parse-AFP-0.25/view/lib/Parse/AFP.pm) declares CC0 1.0. |
| Other origins | 14 | Excluded from the run. No sufficiently clear grant for these particular inputs in this automated comparison. |

The following identifiers omit the common `.afp` suffix. A download
link alone does not establish reuse rights. These decisions apply only to this test.

| Excluded input | Evidence or open issue |
| --- | --- |
| `cmyip_oc_samples_Bank_Statement_REF` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `cmyip_original` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `cmyip_97376` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `ibm_afpanlyz` | [IBM afpanlyz](https://public.dhe.ibm.com/printers/tools/analyzer/) needs sample-specific terms. See [IBM terms](https://www.ibm.com/legal/terms). |
| `ibm_arsdemo` | [IBM arsdemo](https://public.dhe.ibm.com/printers/products/aod/demo/) needs sample-specific terms. See [IBM terms](https://www.ibm.com/legal/terms). |
| `afpworld_01_Health_Coverage` | [AFPWorld](https://www.afpworld.com/educate/sample-afp-files.html) provides a Timitoo example with TrueType fonts for download. Reuse terms remain unclear. |
| `cmyip_oc_samples_Letter_Ref` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `shaosil_Sample1` | [AFPParser sample](https://github.com/Shaosil/AFPParser/commit/3231bfa6f1bcb63c1ec4f451052b72a1e0cf75ee) lacks an identified license. |
| `cmyip_fillet` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `cmyip_X80_2C` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `cmyip_font_ttf_courier` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this document and embedded font. |
| `cmyip_font_ttf` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this document and embedded font. |
| `cmyip_img` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |
| `cmyip_x2` | [XAFP project](https://github.com/cmyip/afp_viewer/blob/6d0fb183e867b863032a9e3f7fb29eb1d10306ad/pom.xml) licensing does not settle the origin of this sample. |

## What matched

All 20 inputs round-tripped exactly with `StructuredField`. We counted **404
fields and three Begin Page records**, with the same counts as Rafptor for
every individual input. Seventeen inputs had no source pages. The PDF
report assigns one output page to each of those 17, including the two
standalone image objects. Its full set of 34 PDFs has 117 pages. This
run gives no evidence about the other 14 inputs. An empty document, resource, or malformed
fragment is not a request for a synthetic PDF page. Byte preservation
alone says nothing about semantic or visual fidelity.

| Input | Fields | Source pages | Java result |
| --- | ---: | ---: | --- |
| `afplib_ende` | 64 | 1 | One PDF and SVG page, 37 vector marks |
| `afplib_start` | 64 | 1 | One PDF and SVG page, 45 vector marks |
| `afplib_C0X00006` | 23 | 0 | Font library indexed |
| `afplib_IPDSpan` | 11 | 0 | Explicit repair, 1,344 × 30 pixels |
| `afplib_asciiAndEbcdicComment` | 10 | 0 | Two comment-only page segments indexed |
| `afplib_asciiComment` | 2 | 0 | Commented resource group indexed |
| `afplib_bim` | 21 | 0 | Standalone image, 711 × 497 pixels |
| `afplib_cs` | 14 | 0 | Overlay indexed |
| `afplib_fnirg10` | 14 | 0 | Font library indexed |
| `afplib_hello` | 2 | 0 | Empty document accepted, zero pages |
| `afplib_repeatingGroupVariableLength` | 12 | 0 | Overlay indexed |
| `afplib_unknownSF` | 1 | 0 | Single unsupported field retained, rejected as a library |
| `fop_F1SAMPLE` | 52 | 0 | Standalone form map with five medium maps indexed |
| `fop_expected_named_resource` | 13 | 0 | 221 × 96 raster decoded, invalid placement rejected |
| `fop_expected_resource` | 14 | 0 | 221 × 96 raster decoded, missing ERG rejected |
| `fop_resource_any_name` | 14 | 0 | Page segment indexed, 608 × 200 raster decoded |
| `fop_resource_name_match` | 14 | 0 | Page segment indexed, 608 × 200 raster decoded |
| `fop_resource_name_mismatch` | 14 | 0 | 608 × 200 raster decoded, mismatched end name rejected |
| `fop_resource_no_end_name` | 14 | 0 | Page segment indexed, 608 × 200 raster decoded |
| `parseafp_in` | 31 | 1 | One PDF and SVG page, 51 Unicode characters with explicit Big5 mapping |

Indexing checks resource structure and registration. It does not exercise every
glyph, overlay invocation or printer finishing operation. For all six FOP image
resources, the offline probe also decodes the native image data separately.
It keeps invalid envelopes and placement errors visible. In particular,
`expected_named_resource` uses Position, whose 221 × 96 pt image exceeds
its 56.7 × 24.6 pt object area. Automatic scaling would change the job.

## Interpreting the three PDFs

- `start` and `ende` each yield one page of vector artwork. The published
  conversion report lists 108 extracted characters and no paths in each PDF.
  Our PDFs contain no extractable text. Rafptor's source audits report no PTX
  blocks for either file. The results describe different output representations.
  See [earlier barcode and overlay checks](external-afp-corpus.md) for separate evidence.
- `parseafp_in` originally failed during resource-group processing. The reader
  now accepts the supported legacy form environment, default font section
  and text axes. Both referenced external font names must be mapped. The
  character-set triplet on BDT describes MO:DCA character parameters. It
  does not establish a text encoding for the selected PTOCA font.
- We supplied Big5 explicitly as a diagnostic hypothesis for both fonts.
  One TRN holds 71 bytes. Java and Docling retained 51 Unicode code points,
  including 25 whitespace characters. Poppler produced 34 code points,
  including eight whitespace characters. All 26 non-whitespace characters
  matched in order after independent Poppler PDF extraction. The published
  report lists 67 PDF characters. Neither count proves the intended encoding,
  the original typeface or visual equivalence. The fallback font for this
  local PDF check was Arphic BKai, supplied from the Linux font package.
  No font, PDF, Docling JSON or sample text is distributed here.

The [native image comparison](visual-fidelity.md#check-native-pixels-in-external-resources)
checks the six FOP image payloads independently of page acceptance.
The optional Docling layout and image settings retained the same 51 code
points on the Big5 diagnostic. The original code page remains unconfirmed.

## Reader changes

The [MO:DCA reference](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf)
describes the Position mapping (p. 360), BFG/EFG and FGD (pp. 554–555),
retired text axes (pp. 558–559) and PGP-1 (p. 600). The supported PGP-1
origin is zero. Form maps can be supplied separately through
`AfpResourceLibrary.read`. Comment metadata does not create visible marks.
An external wrapper and its enclosed object have distinct names. Their
respective end fields are checked in their own scopes.

`AfpPageReader.readImage(input)` reads exactly one BIM–EIM object using
the configured document limits and CMYK transform. The
[IOCA reference](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/ioca-reference-07.pdf)
requires a positive FE92 image-data length. The strict reader rejects
`IPDSpan` because its length is zero. For known malformed bilevel inputs,
`recoverBilevelImage(input)` accepts one complete header, exactly one
uncompressed raster field and a separate terminator. It checks row stride
and height, then repairs only the in-memory length. The probe compares all
40,320 output pixels to the packed bits. No implicit recovery is enabled
in document rendering, Docling or PDF output.

## Reproduce locally

Obtain authorized copies from the manifest's original sources, store them
outside this checkout using the names in its first column and set
`AFP_CASES` to that directory. The offline check verifies the complete
set and fails on changed bytes, unexpected rejection or unexpected acceptance.
It does not fetch files. Use JDK 25 from the repository root.

```sh
mvn -B compile org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile=target/classpath.txt
cp="target/classes:$(cat target/classpath.txt)"
java -cp "$cp" tools/compatibility/CheckCorpus.java "$AFP_CASES"
```

For the optional diagnostic export, follow the [PDF setup](pdf.md#try-afp-to-pdf)
and [Docling setup](../tools/docling/README.md). Choose an embeddable
TrueType font with the required characters, set `TTF`, and use new output names.

```sh
java -cp "$cp" tools/AfpPdf.java "$AFP_CASES/parseafp_in.afp" output.pdf "$TTF" \
    --font X1GT12=Big5 --font X1M40T=Big5
python tools/docling/afp_docling.py "$AFP_CASES/parseafp_in.afp" output.json \
    --charset IBM500 --font X1GT12=Big5 --font X1M40T=Big5
```

[Test run](https://github.com/carstenartur/afp/actions/runs/52392971850) on Linux, JDK 25.
