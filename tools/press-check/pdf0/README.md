# Optional print PDF checks with pdf0

Use this independent check alongside the [AFP preflight](../preflight.py)
and a proof from the intended print system. The Go runner calls the
[pdf0 v0.9.1 validation library](https://github.com/mgilbir/pdf0/blob/v0.9.1/docs/validators.md)
directly. Its upstream CLI omits these two checks. No Go component is
needed for the Java library or the viewer.

## Build and run

Use Go 1.27 or newer. From the AFP repository root, build the checker
before processing private files. The first step downloads modules to the
Go cache. The build uses those pinned dependencies offline.

```sh
mkdir -p target
(
    cd tools/press-check/pdf0 &&
    go mod download &&
    go mod verify &&
    GOPROXY=off go build -mod=readonly -trimpath -o ../../../target/afp-pdf0 .
)
target/afp-pdf0 x4 target/plate-proof/x4.pdf target/plate-proof/x4-icc.pdf
target/afp-pdf0 vt1 target/plate-proof/vt1.pdf target/plate-proof/vt1-icc.pdf
```

Replace the example paths with your [print exports](../../../docs/production-pdf.md).
The runner reads files locally. Treat its output as private because paths and
diagnostics may contain document data. Use a resource-limited environment
for untrusted input.

| Exit | Meaning |
| --- | --- |
| 0 | All inputs passed the rules implemented for the requested profile. |
| 1 | At least one finding, including any checker limit or internal finding. |
| 2 | Invalid arguments or at least one file could not be read or parsed. |

All findings count toward the status. The runner prints at most 25 details
per file and keeps checking the remaining files.

## Coverage

`x4` requests PDF/X-4 explicitly. `vt1` combines PDF/X-4 checks with
PDF/VT-1 identification and DPart checks. Coverage is partial.
For example, removing a page's link to its recipient leaf escaped pdf0
v0.9.1 in a negative test. The AFP preflight checks that link. Conversely,
pdf0 expects an Info dictionary with an explicit trapping status even
when XMP contains that status. ISO 15930-7:2010 §6.10.2 allows omission of
Info. Inspect findings against the relevant standard before drawing a
conclusion about conformance.

This MIT-licensed runner depends on pdf0, formalis, forme and golittlecms
(MIT), gopenjpeg (BSD-2-Clause) and golang.org/x/text (BSD-3-Clause).
Only module references and checksums are included here. Retain all
applicable license notices if you redistribute a compiled checker.
