# AFP documentation

[Project home](../README.md) · [Deutsch](../README.de.md) · [Live gallery](https://carstenartur.github.io/afp/) · [Release notes](releases/0.1.0-alpha.3.md)

Start with the input you have and the result you need. The guides describe
the source in this checkout. For a released package, use the documentation
at the corresponding Git tag.

## Open or convert a document

| I want to… | First step | What to check |
| --- | --- | --- |
| Open an AFP file without installing Java | [Try the gallery](browser-rendering.md#afp-gallery) | Use the [advanced viewer](https://carstenartur.github.io/afp/viewer.html) for external resources and colour profiles. |
| Write one SVG per page | [Run the Java sample](user-guide.md#run-the-sample) | A new output directory should contain `page-1.svg`. |
| Find a section in a long print job | [Navigate by document and page group](browser-rendering.md#navigate-a-print-job) | [Try the 1,000-page example](https://carstenartur.github.io/afp/viewer.html?sample=meer) or opt in to search named fields and logical tags. |
| Find a phrase and inspect its source | [Search page text](browser-rendering.md#search-page-text) | [Follow the preview](field-inspection.md#follow-the-preview) to see the fields on the matching page. |
| Export only one group | [Select a PDF range](browser-rendering.md#local-pdf-download) | Check numbered [bookmark destinations](pdf.md#bookmark-destinations) against the exported pages. |
| Count pages without painting them | [Listen for page events](user-guide.md#count-pages-without-rendering) | A resource file can legitimately have no pages. |
| Compare two versions | [Open both files locally](compare-viewer.md) or [run a JVM comparison](production.md#compare-a-migration) | Check pixel changes, text, page counts and metadata independently. |
| Check a delivery batch | [Rehearse PDF output](production.md#rehearse-pdf-output) and [split recipients](production.md#separate-recipients) | Verify the grouping policy and the page ranges in the manifest. |
| Prepare physical output | [Inspect sheet sides and barcodes](production-sheets.md) | Verify [PCL margins and tray mappings](production.md#check-sheets-and-produce-pcl) or [IPP capabilities](production-ipp.md). |
| Exchange a CMYK print job | [Export PDF/X-4 or PDF/VT-1](production-pdf.md) | Supply the production profile and check an independent press preflight and proof. |
| Diagnose output from a writer | [Validate a print file](validator.md) | Compare the actual value at the reported byte with the permitted range. Save the JSON report for your build. |
| Find a tag or inspect a damaged stream | [Inspect fields and export metadata](field-inspection.md) | Check scope, code page and diagnostics before using private values. |
| Generate a searchable PDF | [Run the PDF example](pdf.md#try-afp-to-pdf) | The example verifies one page and its text with Poppler. Glyph outlines have no searchable text. |
| Produce PDF/A-2b | [Supply fonts and a verified sRGB profile](pdf.md#export-on-the-jvm) | Validate the file with veraPDF and compare the appearance separately. |
| Extract text, tables and pictures | [Import a local file into Docling](../tools/docling/README.md) | Check estimated text bounds and inferred rows. Image embedding is optional. No OCR runs. |
| Decode a standalone image | [Read an image object](user-guide.md#standalone-images) | The API expects a single image, including its begin and end fields. |

## Diagnose a result

- **An input stops partway through.** Check [processing limits](user-guide.md#limits-and-memory), [troubleshooting](user-guide.md#troubleshooting) and the [supported subset](user-guide.md#compatibility). Discard incomplete output.
- **A font is missing or text looks wrong.** Identify the [font type and code page](foca-resource-architecture.md), then supply the [resource library](user-guide.md#supply-an-afp-resource-library) or check [mixed EBCDIC text](browser-rendering.md#mixed-foca-text).
- **Graphics look different.** Check [GOCA support](user-guide.md#graphics-coverage), [CMYK input profiles](user-guide.md#cmyk-image-profiles) and [browser colour comparisons](browser-rendering.md#cmyk-conversion-and-jvm-comparison).
- **Memory use grows on a large job.** Review [page indexing and shared photos](browser-rendering.md#long-documents-and-shared-photos), [banded raster output](browser-rendering.md#raster-output) and [memory accounting](document-jobs.md#memory-accounting).

## Build and integrate

| Area | Guides |
| --- | --- |
| Java library | [Add a Maven dependency](user-guide.md#embed-the-library) · [Build and debug](developer-guide.md) |
| JavaScript and WebAssembly | [npm module](../tools/teavm/npm/README.md) · [Build the viewer](browser-rendering.md#build-the-viewer) · [Print compatibility](browser-rendering.md#print-compatibility) |
| Internals | [Architecture](architecture.md) · [Rendering contracts](rendering.md) · [Document jobs](document-jobs.md) |
| Multiple input formats | [Shared core with JavaPostScript](../document-core/README.md#building-the-consumers) · [PDF input, PCL text and XSL-FO](document-jobs.md#additional-channels) |
| Project maintenance | [Contributing](../CONTRIBUTING.md) · [Security](../SECURITY.md) · [Release and distribution](publication.md) · [Citation](../CITATION.cff) |

## Evidence and scope

The results apply to the named inputs, revisions and environments. A preserved
record, a decoded image and a correctly rendered page are different checks.

| Question | Evidence |
| --- | --- |
| How was this software developed? | [Implementation provenance, AI assistance and licenses](provenance.md) |
| Which external files were checked? | [Rafptor comparison](rafptor-comparison.md) · [Fixture admission rules and interoperability results](external-afp-corpus.md) |
| How close are the rendered pages? | [Image samples, page overlap and the stretched image case](visual-fidelity.md) |
| How closely do browser colours match the JVM? | [Twelve comparisons on macOS](browser-rendering.md#manual-icc-regression-on-macos) |
| What did the performance tests measure? | [600 dpi raster export](raster-600.md) · [Streaming](streaming-performance.md) · [Rendering](rendering-performance.md) |

### Historical records

[Architecture review](architecture-review.md) · [Pre-publication review](publication-review.md) · [First alpha](releases/0.1.0-alpha.1.md) · [Second alpha](releases/0.1.0-alpha.2.md)
