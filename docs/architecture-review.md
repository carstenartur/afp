# Architecture review
Historical design review. See [current architecture](architecture.md) for implemented changes.

## Current strengths

- Reader and renderer interfaces decouple input formats from output backends.
- A common page model represents text, paths, images and transforms.
- Binary framing and semantic interpretation are separate.
- IOCA now has one shared semantic state machine.
- Synchronous page emission permits bounded document-level processing.

## Improvements before broadening format support

1. Move the neutral page model and receiver contract out of the render package in a planned compatibility-preserving migration. Model utilities should not depend on renderer packages.
2. Introduce a raster codec interface and explicit codec registry. Separate compressed input limits, decoded pixel limits, raster storage and placement. Do not put compression algorithms in the IOCA state machine.
3. Replace integer lifecycle states with named states and test illegal transitions. Use formal grammars for nested structures where they improve validation; retain bounded binary framing separately.
4. Extract page/object environment and resource scope management from AfpPageReader into focused components. Keep format-specific unit and origin rules in adapters.
5. Introduce immutable reader limits and per-document resource budgets, including total decoded pixels and nesting depth.
6. Separate semantic document events from visual page output. Preserve explicit versus inferred structure.
7. Validate against normative specifications and independent real-world fixtures. Synthetic fixtures alone do not demonstrate conformance.

## Dependency direction

Input adapters -> neutral model and receiver contracts <- output adapters.

Codec implementations depend on neutral raster contracts; format adapters select codecs. No output backend should depend on AFP parsing.

## Scope

This is an incremental source review, not a complete conformance, performance or dependency audit. Preserve existing public APIs where feasible; avoid adding dependencies without a concrete requirement.

## Follow-up at afc5c73, 26 December 2026

The JVM and TeaVM paths share framing and the grammar. AfpPageReader and
PreviewReader independently dispatch field IDs and maintain resource state.
Extending only one reader risks accepting a resource in one path while the
other rejects it. For the [external samples](external-afp-corpus.md#local-afplib-comparison-26-december-2026),
first add a synthetic resource group test at the grammar boundary. Then test
both readers against the same group, including an unresolved reference and
a resource that goes out of scope. Share the classification of resource
envelopes while keeping font resolution and surface creation backend-specific.

The comparison workflow had coupled parser benchmarks to RasterRenderSession,
which is absent in both historic baselines. Both isolated worktrees now use
the same parser-only harness from e294d9e. Normal tests still use the current
rendering harness. Three-page smoke runs passed for both profiles on the
current revision and each corresponding baseline. These runs check compatibility
only and do not update the performance estimates.

## Shared core review, 27 December 2026

AFP cdbf2d5 and JavaPostScript fe4ee6d contain identical copies of 31 Java
files under document-core/src/main/java (Git tree a1e2023). The standalone
builds each need a copy. The joint reactor compiles the AFP copy once and
links both interpreters to that artifact. Its tests alone cannot detect
edits to the unused JavaPostScript copy. Run the [source comparison](../integration/check-core.py)
before [joint verification](../document-core/README.md#building-the-consumers).
It compares relative paths and file contents, including additions and removals.

Keep AFP resource lookup, PostScript execution and their respective page
adapters in the consumers. Share the job limits, neutral drawing operations
and output code. Once a matching core artifact is published, both standalone
builds can switch together to a pinned dependency. Until then, keep the two
standalone builds reproducible from individual checkouts.
