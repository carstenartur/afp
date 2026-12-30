# Security policy

During development, security fixes target the main branch. There are no maintained release branches yet.

## Report privately

Use [GitHub private vulnerability reporting](https://github.com/carstenartur/afp/security/advisories/new) when enabled. If unavailable, contact Carsten Hammer directly using the email in [the maintainer’s security contact instructions](https://github.com/carstenartur/Photographer/blob/main/SECURITY.md). Include AFP in the subject. Avoid public issues, discussions and pull requests for unpatched vulnerabilities.

Include the revision, JDK, operating system, resource limits, expected behavior, observed impact and minimal synthetic reproduction steps. Agree on a secure channel before sending sensitive files. Never send customer print jobs or licensed fonts. Coordinate disclosure with the maintainer while a fix and regression test are prepared.

## Processing untrusted files

Treat streams, compressed images, profiles and embedded fonts as untrusted.
For unattended conversion, isolate the reader in a low-privilege process
with memory, CPU, time and output limits, no network and a private
working directory. Allowlist external fonts and profiles. Keep the JDK
and dependencies current. Protect temporary files, previews, recipient
labels, diagnostics and CI artifacts as you would the original data.
Discard incomplete output after any error.

### PPML packages and embedded programs

- Pass the original XML or ZIP to the [PPML reader](docs/ppml.md#read-the-xml-on-the-jvm).
  It rejects DTDs, disables external entity resolution and checks ZIP
  paths and expanded sizes in memory. Avoid extracting the archive first.
  Supply only the local resources intended for this job. Never translate
  a manifest reference into a filesystem read or network request.
- Apply [package and image limits](docs/ppml.md#supported-print-profile)
  before rendering. XML validation and checksums cannot establish who
  supplied the artwork or bound PDFBox and image decoder memory. The
  browser parses PPML on its main thread. Close the preview when finished.
- Treat embedded PostScript as executable code. The CLI and browser do
  not run it. The JVM requires an [explicit interpreter](docs/ppml.md#use-javapostscript).
  Enable it only for approved jobs. Isolate the interpreter, deny access
  to host files and networks, and bound instructions per replay and total
  work across repeated objects and pages.
