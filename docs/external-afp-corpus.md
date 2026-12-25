# External AFP corpus

Candidate sources (public access does not imply redistribution permission):

- https://fileformats.archiveteam.org/wiki/AFP — linked zipped AFP sample.
- https://readafp.com/inspect-sample/goca_demo — GOCA example, 677 bytes, 31 fields.
- https://readafp.com/inspect-sample/overlay_demo — overlay example, 716 bytes, 21 fields.
- https://github.com/yan74/afplib — samples and test data candidates.
- https://github.com/afpdev/alpheusafpparser — test_dir candidate; repository GPL-3.0.
- https://www.afpconsortium.org/freeafptools.html — independent tools directory.

Before importing each binary, establish exact source URL and revision, fixture-specific
license, SHA-256, expected page count and supported feature categories. Do not copy
fixtures of uncertain provenance into the repository. Keep external downloads
opt-in, bounded and checksum-verified. Record parser rejection separately from
rendering differences; never silently skip unsupported content.

Apache FOP generated fixtures complement rather than replace existing public files.
No external binary has yet been imported or validated.

## Fixture admission policy

Maintain two separate tracks:

1. Permanent regression corpus: admit only files with verified fixture-specific
   redistribution rights compatible with this repository. Preserve notices,
   attribution, source revision and checksum. Repository-level licensing alone
   is insufficient where sample provenance is unclear.
2. One-off external compatibility evaluation: use lawfully obtained files only
   where applicable terms permit testing. Non-MIT licensing alone is not a
   reason to exclude a file from this track. Do not commit the binaries, publish
   their rendered contents, upload them to CI artifacts, or add automatic CI
   downloads without separate permission. Record only permitted metadata,
   feature coverage, error categories and aggregate results.

Unknown rights are not permission. Do not bypass access restrictions.
Generated Apache FOP fixtures remain a separate reproducible test track.
