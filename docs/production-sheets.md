# Plan printed sheets and check barcodes

[Documentation](README.md) · [Compatibility](user-guide.md#compatibility) · [Validation](validator.md)

## Account for the back of each sheet

A three-page duplex letter followed by a one-page invoice normally needs
three sheets when the two items go to different recipients. The first
sheet holds pages 1 and 2, the second holds page 3 and a blank back, and
the third holds page 4 and a blank back. The two blank backs belong to the
print plan. They do not appear in text extraction or change page numbers.

Call [AfpSheetPlanner](../src/main/java/io/github/carstenartur/afp/AfpSheetPlanner.java)
on a fresh input stream before opening the same immutable bytes for rendering.
Check the source and page count before handing the result to a printer target.

```java
try (var input = java.nio.file.Files.newInputStream(source)) {
    var defaults = new SheetPlan.Media(SheetPlan.Sides.DUPLEX, 0, 1);
    var plan = AfpSheetPlanner.plan(input, defaults, AfpSheetPlanner.Breaks.OUTER_GROUPS);
    System.out.printf("%d pages on %d sheets%n", plan.pages(), plan.physicalSheets());
    for (var sheet : plan.sheets()) {
        System.out.printf("front %d, back %d, tray %d, copies %d%n",
                sheet.front(), sheet.back(), sheet.tray(), sheet.copies());
    }
}
```

Import `io.github.carstenartur.afp.AfpSheetPlanner` and
`io.github.carstenartur.document.print.SheetPlan`. Supply a `Path` named
`source`. The convenience method `plan(input)` assumes simplex, one copy
and the device default tray when the job supplies no media controls.

- Every document starts on a fresh sheet. The default `OUTER_GROUPS`
  policy also ejects at both edges of a top-level named group. Use this
  when each such group identifies a recipient. Verify that assumption
  against the producer's contract. Nested groups do not cause ejects.
- Choose `DOCUMENTS` to allow a back to cross a named-group boundary.
  Both policies eject when a medium map is invoked, even for the same map.
- A zero back means unused on simplex and blank on duplex. A zero tray
  selects the printer default. Explicit selectors must be mapped for the
  actual device. Match paper size and orientation separately.
- [SheetPlan](https://github.com/carstenartur/document-core/blob/main/document-print/src/main/java/io/github/carstenartur/document/print/SheetPlan.java)
  also works with other page producers. Add pages to `SheetPlan.Builder`
  using `page(media)`, call `eject()` at recipient boundaries, then
  `build()`. Copies refer to each physical sheet, in source order.

## AFP profile

The planner follows [MO:DCA AFPC-0004-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/modca-reference-10.pdf),
pp. 93–95, 233–234 and 276–283. It accepts a single print-file form map,
using the first medium map by default, explicit IMM selections, and internal
medium maps at page boundaries. It records at most 4,096 named maps and one
million source pages. It retains sheet descriptors without duplicating
page content for copies.

| Control | Supported values |
| --- | --- |
| MCC | One simplex subgroup or one matching duplex pair with consecutive ranges and equal counts, 1–255 copies per sheet |
| MMC F4 | 1 simplex, 2 normal duplex, 3 tumble duplex |
| MMC E0 and E1 | Format 1 or 2 and a corresponding media source selector |
| MMC FC | 1-up |
| PGP | Default placement only |

Validate the job separately. This planning pass handles side assignment,
source selection and counts. It cannot certify stock availability, printer
margins, finishing or page appearance. Unsupported controls such as N-up,
unresolved IMM references and mismatched duplex subgroups stop planning.
The logical page readers retain their own [resource limits](architecture.md#form-resources-and-barcodes).
In particular, the planner can inspect internal medium maps even when the
rendering backend does not support the job's resource layout.

## Barcode profile

[MatrixBarcode](../src/main/java/io/github/carstenartur/afp/MatrixBarcode.java)
uses [BCOCA AFPC-0005-10](https://www.afpconsortium.org/uploads/1/1/8/4/118458708/bcoca-reference-10.pdf),
the Bar Code Symbol Descriptor, Table 13, each symbol's special-function
parameters and Figure 18. The page-relative object area supports clockwise
quarter turns. Supply the quiet zone outside the symbol, black ink, no
human-readable interpretation, equal measurement units and no negotiated
symbol width. The default module and bar heights follow Table 13.

| Type and modifier in hex | Input profile |
| --- | --- |
| 1C 00 | Data Matrix ECC 200, automatic dimensions or explicit supported square or rectangular size, including multiple regions |
| 11 02 | Code 128, up to 80 characters in the CPGID 1303 subset of Latin letters, digits, space, full stop, dash, slash, comma, colon and number sign |
| 20 02 | QR Code Model 2, automatic version or 1–40, correction levels L, M, Q and H |
| 1E 00 | Full PDF417, 1–30 data columns, 3–90 rows or automatic minimum, security levels 0–8 and no macro block |

The two-dimensional profiles accept printable ASCII, with no EBCDIC
translation, structured append, GS1 modes or interpreted escapes. For
literal backslashes use the ignore-escapes flag. QR excludes tilde.
The barcode data field is limited to 1,039 bytes including parameters.
An explicit symbol must fit its data and the available object area.
Verify the printed result with the intended scanner and stock.

[Barcode readback tests](../src/test/java/io/github/carstenartur/afp/BarcodeReadbackTest.java)
generate AFP, compare Java and preview page models, paint them and decode
the resulting pixels. [Sheet tests](../src/test/java/io/github/carstenartur/afp/SheetPlanTest.java)
cover map selection, blank backs, copy counts and unsupported combinations.

```sh
mvn -B -Dtest=SheetPlanTest,BarcodeReadbackTest,FormResourcesTest,LegacyFormMapTest test
```

The existing ZXing Core dependency provides barcode encoding and JVM test
decoders. The browser compiler adapts the charset availability query in
ZXing's ECI lookup to the same runtime's `Charset.forName` because TeaVM
0.14.1 lacks `Charset.isSupported`. Keep the [third-party notices](provenance.md#browser-distribution)
with any browser redistribution.
