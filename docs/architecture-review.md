# Architecture review

[Current architecture](architecture.md) · [Rendering contracts](rendering.md) · [Verification guide](developer-guide.md)

This is the record of design decisions from December 2026. The table
connects the original review questions to the implementation. For current
format support, use the [compatibility table](user-guide.md#compatibility).

## Review findings and implementation

| Review question | Where to verify the result |
| --- | --- |
| Can a second interpreter reuse the output layer? | [Document Core](document-core.md) defines portable page replay. The AFP-specific `PageModel` remains public for compatibility. |
| Can an image codec change independently of the IOCA grammar? | [IocaImageReader](../src/main/java/io/github/carstenartur/afp/IocaImageReader.java) selects the registered raster codecs. [Rendering contracts](rendering.md) describe their output. |
| Where do page and object states live? | [Semantic state](architecture.md#semantic-state) covers document, page and text lifetimes. [Form resources](architecture.md#form-resources-and-barcodes) describe shared interpretation. |
| What bounds the reader's work? | [Reader limits](user-guide.md#limits-and-memory) and [job memory accounting](document-jobs.md#memory-accounting) cover separate budgets. |
| Which text can be extracted? | [Logical content](document-jobs.md#additional-channels) distinguishes source order from inferred reading order. [Docling](../tools/docling/README.md) consumes resolved marks. |
| How do we check independent inputs? | [External corpus](external-afp-corpus.md) and [Rafptor audits](rafptor-comparison.md) document inputs, exclusions and reproducible comparisons. |

## Dependency direction

The input adapters and output backends depend on the portable contracts.
The adapters interpret format-specific units and select codecs. The
portable output code has no dependency on either parser.

## Scope

The review covers source structure and selected tests. Independent printer
conformance and a complete dependency audit remain outside its scope.

## Follow-up at afc5c73, 26 December 2026

At this revision the JVM and TeaVM paths shared framing and grammar but
dispatched field IDs separately. This made it possible for a resource to
succeed on only one path. The current [page interpreter](architecture.md#form-resources-and-barcodes)
shares lifecycle and resource handling while retaining adapter-specific
font resolution and surface creation.

The comparison workflow had coupled parser benchmarks to RasterRenderSession,
which is absent in both historic baselines. Both isolated worktrees used
the same parser-only harness from e294d9e. The regular tests used the
rendering harness. Three-page smoke runs passed for both profiles on that
revision and each corresponding baseline. These runs check compatibility
only and do not update the performance estimates.

## Shared core ownership

The review on 27 December 2026 found identical source trees in AFP
cdbf2d5 and JavaPostScript fe4ee6d. Testing only one copy in the former
joint reactor could miss a change to the other copy.

The [independent repository](https://github.com/carstenartur/document-core)
owns shared contracts, rendering and output modules. Both interpreters
select tested versions through the [Document Core BOM](document-core.md).
AFP keeps its resource lookup and native operations. JavaPostScript
keeps its interpreter. The [joint check](developer-guide.md#build-with-javapostscript)
exercises two independently built consumers on one class path.
