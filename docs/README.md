# AFP and PPML documentation

[Project home](../README.md) · [Deutsch](../README.de.md) · [Live gallery](https://carstenartur.github.io/afp/) · [Search the online guides](https://carstenartur.github.io/afp/docs/) · [Release notes](releases/0.1.0-alpha.3.md)

Start with the input you have and the result you need. The guides describe
the source in this checkout. For a released package, use the documentation
at the corresponding Git tag.

**First visit** · [Compare versions](compatibility.md#versions) · [Match input to output](compatibility.md#formats-at-a-glance) · [Choose an output](compatibility.md#output-targets) · [Review the limits](compatibility.md#limits)

- **Java developers** can [render a first page](user-guide.md#run-the-sample)
  and run the [Java recipes](cookbook.md) for field counts, group ranges,
  PDF splitting, comparisons and original CMYK data.
- **Web developers** can [install the npm package](npm.md), try the
  [first-page example](../tools/teavm/npm/README.md#display-the-first-page)
  or [host the complete viewer](browser-rendering.md#build-the-viewer).
- **Print operators** can [review page pairs](production-sheets.md#account-for-the-back-of-each-sheet),
  [rehearse a conversion](production.md#rehearse-pdf-output) and
  [check the finished press PDF](production-pdf.md#check-the-finished-file).

## Open or convert a document

| I want to… | First step | What to check |
| --- | --- | --- |
| Open an AFP file without installing Java | [Try the gallery](browser-rendering.md#afp-gallery) | Use the [advanced viewer](https://carstenartur.github.io/afp/viewer.html) for external resources and colour profiles. |
| Write one SVG per page | [Run the Java sample](user-guide.md#run-the-sample) | A new output directory should contain `page-1.svg`. |
| Find a section in a long print job | [Navigate by document and page group](browser-rendering.md#navigate-a-print-job) | [Try the 1,000-page example](https://carstenartur.github.io/afp/viewer.html?sample=meer) or opt in to search named fields and logical tags. |
| Find a phrase and inspect its source | [Search page text](browser-rendering.md#search-page-text) | [Follow the preview](field-inspection.md#follow-the-preview) to see the fields on the matching page. |
| Deliver native AFP | [Reprint a recipient](native-afp.md) or [compose letters](native-afp.md#create-a-job-in-java) | Check resource dependencies, pixels and sheet assignments. [Mask sensitive pixels](native-afp.md#edit-one-field-or-mask-a-proof) separately. |
| Work with raster pages | [Use Java ImageIO](imageio.md) or [ImageJ and Fiji](imageio.md#imagej-and-fiji) | Select individual pages, preserve physical size or export a stack. |
| Export only one group | [Select a PDF range](browser-rendering.md#local-pdf-download) | Check numbered [bookmark destinations](pdf.md#bookmark-destinations) against the exported pages. |
| Count pages without painting them | [Listen for page events](user-guide.md#count-pages-without-rendering) | A resource file can legitimately have no pages. |
| Inspect a PPML job | [Try the two-recipient sample](https://carstenartur.github.io/afp/?sample=muster) | Check each page range and the shared graphic. [PPML in the development build](ppml.md) covers ZIP files and local resources. |
| Create a PPML job | [Write reusable objects](ppml.md#write-a-reusable-object) or [convert an AFP group](ppml.md#convert-a-job) | Check the recipient boundaries. Keep the original file for its text, metadata and colour separations. |
| Find inserted or moved pages | [Align AFP, PPML and PDF pages](ppml.md#align-pages-across-formats) | Repeated page images can be ambiguous. Verify the record order separately. |
| Compare two versions | [Open both files locally](compare-viewer.md) or [run a JVM comparison](production.md#compare-a-migration) | Check pixel changes, text, page counts and metadata independently. |
| Check a delivery batch | [Rehearse PDF output](production.md#rehearse-pdf-output) and [split recipients](production.md#separate-recipients) | Verify the grouping policy and the page ranges in the manifest. |
| Prepare physical output | [Inspect sheet sides and barcodes](production-sheets.md) | Verify [PCL margins and tray mappings](production.md#check-sheets-and-produce-pcl) or [IPP capabilities](production-ipp.md). |
| Exchange a CMYK print job | [Export PDF/X-4 or PDF/VT-1](production-pdf.md) | Supply the production profile and check an independent press preflight and proof. |
| Diagnose output from a writer | [Validate a print file](validator.md) | Compare the actual value at the reported byte with the permitted range. Save the JSON report for your build. |
| Inspect a damaged stream | [Choose a reading policy](field-inspection.md#choose-a-reading-policy) | Recovery can skip data. Keep the original file. |
| Export logical tags or index entries | [Read TLE and IEL fields](metadata-tags.md) | [Export JSON or CSV](field-inspection.md#export-decoded-attributes) and review the scope and code page. |
| Search private NOPs | [Select a profile](nop-profiles.md#select-a-profile) | Confirm the producer's layout before [searching in the viewer](nop-profiles.md#search-private-nops-in-the-browser). |
| Generate a searchable PDF | [Run the PDF example](pdf.md#try-afp-to-pdf) | The example verifies one page and its text with Poppler. Glyph outlines have no searchable text. |
| Produce PDF/A-2b | [Supply fonts and a verified sRGB profile](pdf.md#export-on-the-jvm) | Validate the file with veraPDF and compare the appearance separately. |
| Extract text, tables and pictures | [Import a local file into Docling](../tools/docling/README.md) | Check estimated text bounds and inferred rows. Image embedding is optional. No OCR runs. |
| Decode a standalone image | [Read an image object](user-guide.md#standalone-images) | The API expects a single image, including its begin and end fields. |

## Diagnose a result

- **An input stops partway through.** Check [processing limits](user-guide.md#limits-and-memory), [troubleshooting](user-guide.md#troubleshooting) and the [supported subset](compatibility.md#input-and-inspection). Discard incomplete output.
- **A font is missing or text looks wrong.** Identify the [font type and code page](foca-resource-architecture.md), then supply the [resource library](user-guide.md#supply-an-afp-resource-library) or check [mixed EBCDIC text](browser-rendering.md#mixed-foca-text).
- **Graphics look different.** Check [GOCA support](user-guide.md#graphics-coverage), [CMYK input profiles](user-guide.md#cmyk-image-profiles) and [browser colour comparisons](browser-rendering.md#cmyk-conversion-and-jvm-comparison).
- **Memory use grows on a large job.** Review [page indexing and shared photos](browser-rendering.md#long-documents-and-shared-photos), [banded raster output](browser-rendering.md#raster-output) and [memory accounting](document-jobs.md#memory-accounting).

## Build and integrate

| Area | Guides |
| --- | --- |
| Java library | [Add a Maven dependency](user-guide.md#embed-the-library) · [Build and debug](developer-guide.md) |
| JavaScript and WebAssembly | [Install or build the npm module](npm.md) · [Package reference](../tools/teavm/npm/README.md) · [Build the viewer](browser-rendering.md#build-the-viewer) · [Print compatibility](browser-rendering.md#print-compatibility) |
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
| Which CMYK values survived? | [Supported source marks](production-pdf.md#which-separations-survive) · [Decoded samples and Ghostscript plates](../tools/press-check/plates.md) |
| What do independent PDF checks cover? | [PDF/A-2b](pdf.md#local-evidence-26-december-2026) · [PDF/X-4 and PDF/VT-1 with pdf0](../tools/press-check/pdf0/README.md) · [Separate pypdf checks and limits](../tools/press-check/README.md) |
| What did the performance tests measure? | [600 dpi raster export](raster-600.md) · [Streaming](streaming-performance.md) · [Rendering](rendering-performance.md) |

### Historical records

[Architecture review](architecture-review.md) · [Pre-publication review](publication-review.md) · [First alpha](releases/0.1.0-alpha.1.md) · [Second alpha](releases/0.1.0-alpha.2.md)
