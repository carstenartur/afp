# AFP and PPML compatibility

[Documentation](README.md) · [Java recipes](cookbook.md) · [Browser viewer](browser-rendering.md) · [npm](npm.md)

Choose the **input, runtime and output** together. A scanner can preserve a
field that the renderer cannot draw. A page visible in the viewer can still
fail PDF export. Start with one representative job and the original fonts,
code pages and resource files. Keep the original stream.

## Versions

| Version | How to obtain it | Scope |
| --- | --- | --- |
| [0.1.0-alpha.1](releases/0.1.0-alpha.1.md) | [GitHub assets](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.1) | First reader, structure checks, Java2D, SVG and browser preview |
| [0.1.0-alpha.2](releases/0.1.0-alpha.2.md) | [Java tag](https://github.com/carstenartur/afp/tree/v0.1.0-alpha.2) and [npm package](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.2) | Shared core, raster bands, native PDF and PDF/A-2b. Use the [tagged API](https://github.com/carstenartur/afp/blob/v0.1.0-alpha.2/tools/teavm/npm/README.md). |
| [0.1.0-alpha.3](releases/0.1.0-alpha.3.md) | [GitHub assets](https://github.com/carstenartur/afp/releases/tag/v0.1.0-alpha.3) and [npm package](https://www.npmjs.com/package/@carstenhammer/afp/v/0.1.0-alpha.3) | AFP inspection, profiled preview, [browser API](npm.md#choose-a-version) and JVM print targets. No PPML. |
| Development (`main`) | [Source](https://github.com/carstenartur/afp), [live viewer](https://carstenartur.github.io/afp/viewer.html) or [locally built npm package](npm.md#build-the-npm-archive) | Adds the optional JVM PPML module, `openPpml` and cross-format page alignment. Record the commit when comparing builds. |

Run `npm view @carstenhammer/afp dist-tags --json` to check `latest` and
`alpha`, or [install an exact version](npm.md#install-from-npm).
The [live viewer](https://carstenartur.github.io/afp/viewer.html)
follows successful deployments from `main`. Check the [distribution guide](publication.md#verify-a-release)
before depending on a particular binary.

## Formats at a glance

Start with the input in the first column. The table lists available
routes in this checkout. PPML features require a build after alpha.3.

| Input | JVM processing and output | Browser |
| --- | --- | --- |
| [AFP print stream](user-guide.md) | [Page outputs](#output-targets) include SVG, Java2D, PNG, PDF, PDF/A-2b, PDF/X-4, PDF/VT-1, PCL 5e and PWG Raster. Also [PPML proofs](ppml.md#convert-a-job). | View, inspect, validate and compare. Export SVG, PNG, PDF or PDF/A-2b with the [browser API](npm.md#read-and-export-a-page). |
| [Native AFP output](native-afp.md) (development build) | Copy, package resources, reprint, merge, edit fixed-length values, mask RGB proofs and compose simple letters. | Extract a self-contained page or outer group and [trace preview objects](field-inspection.md#trace-a-visible-object). |
| [ImageIO and ImageJ](imageio.md) (development build) | Read AFP and standalone IOCA. Write multipage raster AFP with raw samples, Group 4 or JPEG. | Java desktop only. Raster output omits native text, tags and job controls. |
| [AFP fields and metadata](field-inspection.md) | Copy complete fields with `StructuredField.write`. Export selected tags and indexes to CSV or JSON, diagnostics to JSON and [content to Docling](../tools/docling/README.md). | Search text, inspect field bytes and hierarchy or download a [JSON validation report](validator.md#interpret-the-json). |
| [PPML 3.0 XML or ZIP](#ppml-in-the-development-build) | Read and validate a subset, compare pages and export PDF, PDF/A-2b or experimental PDF/VT-1. [Compose new ZIP jobs](ppml.md#write-a-reusable-object) with local assets. | Preview JPEG and PNG in live SVG. Jump between documents. No PPML writer or PDF export for these pages. |
| [PDF and PDF/VT-1](ppml.md#convert-a-job) | Render RGB pages for comparison. Convert the supported PDF/VT-1 recipient layout to a PPML proof. A separate [PDF input module](document-jobs.md#additional-channels) supplies rasterized pages to Document Core. | No PDF reader in the AFP viewer. |
| [PostScript](document-jobs.md#connecting-inputs-and-outputs) | Use JavaPostScript for shared page targets or [explicitly enable it for PPML](ppml.md#use-javapostscript). | No PostScript interpreter in the AFP viewer. |
| [PCL text](document-jobs.md#additional-channels) | Optional ASCII text reader with a fixed Letter layout. [XSL-FO](document-jobs.md#additional-channels) reflows structured text. The reader cannot parse raster PCL 5e output. | No PCL reader. |

The [shared core](../document-core/README.md#building-the-consumers) also
supports custom source and target combinations. Copying physical AFP
fields preserves existing bytes. See the [writing profiles and limits](native-afp.md#choose-a-writing-policy) before transforming jobs.

## Input and inspection

For AFP, the **viewer** includes the inspector and validator. The
**module** exposes the [browser API](npm.md) for your application.
Both use the same AFP preview worker. Viewer controls and Java
command-line tools are separate from that API.

| Input or task | JVM | Browser in this checkout |
| --- | --- | --- |
| [Physical fields](field-inspection.md#choose-a-reading-policy) | Preserve field bytes or choose compatible, strict or recovery scanning. Recovery can skip data. | Viewer scans local fields even if a page fails. Module `pageRange` locates a page in the source file. |
| [Writer diagnostics](validator.md#coverage-and-limits) | Run the validator or save JSON from the CLI. Check selected MO:DCA structures, parameters, triplets and references. | Viewer runs the compiled Java checks on demand. A clean report covers the implemented subset only. |
| [Tags and indexes](metadata-tags.md) | Export TLE and IEL records with scope to [JSON or CSV](field-inspection.md#export-decoded-attributes). | Viewer can inspect fields and search selected labels. Treat byte previews as hints. |
| [Private NOPs](nop-profiles.md) | Use a known producer layout and select fields explicitly for export. | [Opt in to a local profile](nop-profiles.md#search-private-nops-in-the-browser) for search. NOPs have no visible page marks. |
| [Documents and named groups](browser-rendering.md#navigate-a-print-job) | [Count events](user-guide.md#count-pages-without-rendering), check [recipient ranges](cookbook.md#check-recipient-ranges) or plan sheets. | Navigate the hierarchy and search text in the viewer. The module supplies one-based pages, text and byte ranges. |
| [External resources](user-guide.md#supply-an-afp-resource-library) | Supply trusted resource groups, overlays, form maps, page segments and fonts. | Select [local files](browser-rendering.md#external-afp-resources) before opening. Neither reader fetches resources by name. |
| [FOCA text](foca-resource-architecture.md#code-widths-and-unicode-mappings) | Fixed single-byte and double-byte codes with supported raster and Type 1 resources. Supply matching code pages. | Also handles [explicitly paired mixed EBCDIC](browser-rendering.md#mixed-foca-text). A missing Unicode label can prevent text search. |
| [Unicode and glyphs](user-guide.md#fonts-and-text) | Selected PTOCA TRN, UCT and GLC, TrueType and OpenType, optional HarfBuzz shaping. | [Browser shaping and FreeType outlines](browser-rendering.md#font-selection-and-outlines) depend on the font and platform. |
| [IOCA images](external-afp-corpus.md#tile-assembly-and-color-checks) | Selected bilevel, gray, RGB, JPEG and CCITT data, including [standalone image objects](user-guide.md#standalone-images). | Embedded images and named resources in a print job. [JPEG containers](browser-rendering.md#decoder-boundaries) have separate limits. |
| Tiled CMYK JPEG | [JVM profile](user-guide.md#cmyk-image-profiles) for display. Native samples are available to press targets. | [Little CMS](browser-rendering.md#cmyk-conversion-and-jvm-comparison) for profiled display. Both runtimes approximate unprofiled CMYK. |
| [GOCA graphics](user-guide.md#graphics-coverage) | Selected text, paths, markers, masks, patterns and RGB or CMYK gradients. | [Preview](browser-rendering.md#goca-line-width) uses IBM500 device text. Check line widths and export restrictions. |
| [BCOCA barcodes](production-sheets.md#barcode-profile) | Data Matrix, Code 128, QR and PDF417 subsets. | Shared page interpreter. Verify quiet zones and read back the printed symbol on the intended stock. |
| Migration checks | [Compare whole jobs](production.md#compare-a-migration), including a physical stream digest. | [Compare corresponding pages](compare-viewer.md) and scan selected fields. An inserted page shifts subsequent pairs. |

## PPML in the development build

Try the [two-recipient sample](https://carstenartur.github.io/afp/?sample=muster)
or [open a local job](ppml.md#open-a-local-job). The two readers share a
[print profile](ppml.md#supported-print-profile) with different media limits.

| Artwork or task | JVM module | Browser preview |
| --- | --- | --- |
| JPEG, PNG | Place and reuse images | Place and reuse images |
| TIFF, PDF, AFP | One TIFF image, one unencrypted PDF page or one AFP page per source | Inspect page information. Rendering a page containing this artwork fails. |
| PostScript | One page via an explicit interpreter | Unsupported for rendering |
| Recipient boundaries | One nonempty `DOCUMENT` per PDF/VT-1 recipient | One-based page ranges and optional labels |
| [Page alignment](ppml.md#align-pages-across-formats) | Compare AFP, PPML and PDF using geometry and RGB pixels. Review ambiguous pairs. | The [viewer comparison](compare-viewer.md) pairs AFP pages by number. |

**Color and text** · Converting AFP or PDF/VT-1 to a PPML proof rasterizes
the job in RGB. Original CMYK separations, vector objects, searchable text
and private metadata are lost. Keep the sources for production.

## Output targets

These are the AFP routes. For PPML use the [conversion guide](ppml.md#convert-a-job).

| Target | Where | Before delivery |
| --- | --- | --- |
| [SVG and Java2D](user-guide.md#render-or-transform) | JVM. Browser offers live SVG and [print SVG](browser-rendering.md#print-compatibility). | Keep the browser handle open for live SVG. Print SVG rejects live embedded text. Review glyph layout. |
| [Raster pages](browser-rendering.md#raster-output) | JVM and browser, including PNG and image-only PDF | Choose a band size within the [device limits](#limits). Rasterized text loses searchability. |
| [Native PDF](pdf.md) and PDF/A-2b | JVM and browser | Supply an embeddable static TrueType fallback for unresolved text. For archiving, add a verified sRGB profile and check with veraPDF. |
| [PDF/X-4](production-pdf.md#export-pdfx-4) | JVM, experimental | Agree on the CMYK condition, trim and bleed. [Check separations](production-pdf.md#which-separations-survive) and obtain a press proof. |
| [PDF/VT-1](production-pdf.md#export-pdfvt-1) | JVM, experimental | Same press checks. Each outermost named page group must represent one recipient and every page must belong to one. |
| [Split PDFs and manifests](production.md#separate-recipients) | JVM | Confirm the producer's grouping convention and inspect output ranges and hashes. Restrict access to all files. |
| [PCL 5e](production.md#check-sheets-and-produce-pcl) | JVM | One-bit portrait A4, Letter or Legal at 300 or 600 dpi. Verify [sheet sides](production-sheets.md), margins and tray mappings. |
| [PWG Raster and IPP](production-ipp.md) | JVM | Stage grayscale or sRGB locally. IPP submission of PDF or PWG Raster is explicit, one-sided and one copy. |
| [Docling](../tools/docling/README.md) | JVM and separate Python environment | Review estimated positions and inferred tables. No OCR. Embedded images can expose uncropped content. |

For [XSL-FO](document-jobs.md#additional-channels), the JVM needs supported
text roles and known reading order or explicit permission to use source
order. IPP is a separate submission step for already prepared output.

## Limits

These are independent limits. Fitting one budget does not guarantee that the
document, a particular page or its output fits the others.

| Stage | Selected limits |
| --- | --- |
| [PPML XML and ZIP](ppml.md#supported-print-profile) | Up to 8 MiB XML, 2,048 entries, 32 MiB per file and 64 MiB total expanded input. The [browser](../tools/teavm/npm/README.md#ppml-image-preview-in-a-development-checkout) caps decoded images at 16 million pixels per page. |
| [JVM page reader](user-guide.md#limits-and-memory) | Default per read of 100 million raster pixels, 64 million encoded bytes and one million outline segments. Repeated placements count. |
| [Browser index and page](browser-rendering.md#limits) | File below 2 GiB, four million fields, 100,000 pages and 64 nested groups. One page can use 16 MiB of input including up to 256 KiB of PTX. |
| [Single surface](../document-core/README.md#high-resolution-replay) | `RasterPage.render` and browser `raster` allow four million pixels, up to 16,384 per axis. |
| [Banded output](../document-core/README.md#high-resolution-replay) | Four million pixels per strip. `RasterPage.renderBands` and `RasterTarget` allow 100 million pixels up to 16,384 × 32,768. `RasterExport` and browser bands and files allow 64 million up to 16,384 per axis. |
| [Native PDF](pdf.md#reuse-decisions) | 500,000 objects, 1–14,400 pt per page dimension and about 16 MiB of page content. Separate byte and resource budgets apply. |

Discard partial output after an error. For large jobs consume results as
they arrive and measure [actual memory use](document-jobs.md#memory-accounting).
[Isolate untrusted documents](../SECURITY.md#processing-untrusted-files).

## Verification

| Question | Recorded evidence | What remains to check |
| --- | --- | --- |
| Were original fields preserved? | [20 external inputs and 404 fields](rafptor-comparison.md) | Only three source pages. Check resource resolution separately. |
| Does the page look right? | [Image samples and reference PDFs](visual-fidelity.md) | Compare representative pages against a trusted independent rendering. |
| Does the PPML layout survive conversion? | [ZIP, XML, placement and pixel checks](ppml.md#reproduce-the-checks) | Results depend on the rasterizer. Verify the supported subset and your printer's interpretation on a real job. |
| Does the preview match Java? | [Twelve browser ICC comparisons](browser-rendering.md#manual-icc-regression-on-macos) | Digital sRGB only. Monitor and printer calibration are separate. |
| Are original inks preserved? | [Four exports of `bim.afp`](../tools/press-check/plates.md) each retained 1,413,468 decoded component samples. | Verify the printing condition and real RIP settings. This fixture uses opaque, unscaled pixels. |
| Is the file ready for production? | [pdf0 and pypdf](production-pdf.md#check-the-finished-file) check parts of PDF/X-4 and PDF/VT-1. [PDF/A results](pdf.md#local-evidence-26-december-2026) apply to separate jobs. | Obtain independent standards validation for the exact output profile and proof the physical result. |

The project code is [MIT licensed](../LICENSE). Check permissions for every
font, input, ICC profile and [third-party component](provenance.md#browser-distribution)
you redistribute.
