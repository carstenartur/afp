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
