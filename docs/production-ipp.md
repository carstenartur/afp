# Stage a local print file and submit it over IPP

[Documentation](README.md) · [Document jobs](document-jobs.md) · [PDF output](pdf.md)

The JVM Document Core supports an explicit printer queue and two document
formats. Use PDF when the queue accepts it and you need live text or paths.
Use PWG Raster to send pixels rendered on the host. This experimental subset
supports one-sided jobs with one copy. Check media size and feed direction
with the queue operator before printing.

## Produce PWG Raster offline

Use a fresh private destination in a trusted directory. Rendering makes no
network requests. The example uses an AFP source and 300 dpi color. The same
target accepts a [JavaPostScript source](document-jobs.md).

```java
import io.github.carstenartur.afp.AfpPageReader;
import io.github.carstenartur.document.DocumentJob;
import io.github.carstenartur.document.print.PwgRaster;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

static void stage(Path afp, Path destination) throws IOException {
    try (var in = Files.newInputStream(afp);
         var out = new BufferedOutputStream(Files.newOutputStream(
                 destination, java.nio.file.StandardOpenOption.CREATE_NEW))) {
        DocumentJob.run(new AfpPageReader().source(in),
                new PwgRaster(out, 300, PwgRaster.Color.SRGB), DocumentJob.Limits.DEFAULT);
    }
}
```

Discard the partial file after any failure. A successful job contains a
single synchronization word and a header per page. The encoder reads up to
128 ARGB rows per strip, respects the job's band budget and compresses both
pixel runs and repeated rows. The target accepts square resolutions from 1
through 1,200 dpi, up to 16,384 pixels per axis and 64 million pixels per
page. It assumes short-edge feed, the default tray and no duplex transform.
Use `Color.SGRAY` for 8-bit grayscale or `Color.SRGB` for 24-bit color.
Grayscale uses linear-light luminance and the sRGB transfer curve.

## Send only after reviewing the file

Constructing `io.github.carstenartur.document.print.IppPrinter` performs
no I/O. Use a trusted, explicitly configured IPPS URI such as
`ipps://printer.example.org/ipp/print`. Do not derive the URI from input
files. The default port is 631. The only cleartext exception is a literal
loopback address (`127.0.0.1` or `[::1]`) with the `ipp` scheme.

- `printer.capabilities()` makes one Get-Printer-Attributes request.
  Inspect `formats()`, `rasterTypes()`, `rasterDpi()` and `sides()`.
- `printer.print(path, IppPrinter.Format.PWG_RASTER)` checks the local file,
  queries the printer and submits a real Print-Job only when its advertised
  capabilities match. It accepts files from this target with a consistent
  profile. It checks the packet lengths and all page headers before transfer.
- `printer.print(path, IppPrinter.Format.PDF)` performs the same negotiation
  for PDF. The local check covers only the PDF signature. Validate and
  review the PDF separately.

Keep the local file stable throughout the operation. Only regular files
up to 2 GiB are accepted. The client requests one copy, one-sided output
and strict attribute fidelity. It requires the queue to advertise that
it accepts jobs, supports Print-Job and offers the requested format and
one-sided mode. PWG additionally requires the color type and square dpi.
There is no discovery, authentication, proxy, redirect following or
automatic job resubmission. Each HTTP exchange allows 10 seconds for
connection, 60 seconds overall and a 256 KiB IPP response.

A receipt contains the IPP job ID, initial job state and operation status.
Confirm completion in the queue. A lost or invalid response can occur
after a printer has accepted the job. Check the queue before attempting
another submission. A compatible endpoint and the loopback tests do not
establish IPP Everywhere certification or physical print fidelity.

## Evidence and scope

The tests use a loopback mock printer and a separate test decoder. They
verify multipage row compression, PDF and raster payloads, format and
resolution refusal, response bounds, malformed packets and no follow-up
submission after an incomplete job receipt.

```sh
mvn -B -Dtest=PwgRasterTest,IppPrinterTest test
```

The implementation uses the published specifications
[PWG 5102.4-2012, sections 4 and 10](https://ftp.pwg.org/pub/pwg/candidates/cs-ippraster10-20120420-5102.4.pdf),
[RFC 8010](https://www.rfc-editor.org/rfc/rfc8010),
[RFC 8011, sections 4.2.1 and 4.2.5](https://www.rfc-editor.org/rfc/rfc8011)
and [RFC 7472](https://www.rfc-editor.org/rfc/rfc7472). It adds no dependency,
third-party implementation or printer-specific driver.
