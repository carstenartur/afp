# Release and distribution

[Documentation](README.md) · [Developer guide](developer-guide.md) · [Provenance](provenance.md) · [Security policy](../SECURITY.md)

AFP for Java is public. A push to `main` can update the hosted viewer.
A successful browser build or Pages deployment does not publish an npm
version or create a Java release.

The [0.1.0-alpha.3 release notes](releases/0.1.0-alpha.3.md) describe this
source version. Check the registry and release list before installing a
specific version. A version recorded in this checkout can precede publication.

## Choose the artifact

| Channel | How to identify the build | Contents and limits |
| --- | --- | --- |
| [GitHub releases](https://github.com/carstenartur/afp/releases) | Tag, commit and release checksums | See the [0.1.0-alpha.2 notes](releases/0.1.0-alpha.2.md) for the Java library and browser assets. Maven runtime dependencies are separate. |
| [npm](https://www.npmjs.com/package/@carstenhammer/afp) | Exact version and registry integrity | Check the [version table](npm.md#choose-a-version) and install the [browser package](../tools/teavm/npm/README.md) including its worker, WebAssembly modules and notices. |
| [Hosted gallery](https://carstenartur.github.io/afp/) | [Pages deployment and live checks](https://github.com/carstenartur/afp/actions/workflows/browser.yml) | Static viewer, three generated examples and the [searchable guides](https://carstenartur.github.io/afp/docs/). This can be newer than the tagged release. |
| [Source checkout](https://github.com/carstenartur/afp) | Full Git commit | Build with JDK 25. The version in the POM alone cannot identify changes after a tag. |
| [Zenodo](https://doi.org/10.5281/zenodo.25653171) | Concept DOI for all versions | Use the version-specific record for a particular release. See [CITATION.cff](../CITATION.cff). |

### Check npm tags

An unversioned install resolves `latest`. The release workflow publishes
with `--tag alpha`, leaving `latest` unchanged. The two tags can point to
different versions. Check both before following a guide. For reproducible
deployments, [pin the exact package](npm.md#install-from-npm).

```sh
npm view @carstenhammer/afp dist-tags --json
npm view @carstenhammer/afp@alpha version dist.integrity
npm view @carstenhammer/afp@latest version dist.integrity
```

## Verify a release

The [release workflow](../.github/workflows/deploy-release.yml) uses the tested artifacts. The [browser release checklist](browser-rendering.md#alpha-release-checklist) explains its targets and artifact lifetimes.

1. Select the intended revision. Compare the root POM, browser package metadata, release notes and citation version. Document the version of the shared core independently.
2. Follow the [build and test guide](developer-guide.md). Check the Java examples, native font coverage and applicable interoperability results on the same revision.
3. Inspect the [browser package check](../tools/teavm/check_pack.py) and the [distribution notices](provenance.md#browser-distribution). Keep customer files, external test data, font programs and profiles out of release artifacts.
4. Match checksums to assets from that release. Run `sha256sum -c SHA256SUMS` on Linux or `shasum -a 256 -c SHA256SUMS` on macOS in a directory containing the listed files. Verify registry integrity separately with `npm view @carstenhammer/afp@0.1.0-alpha.2 dist.integrity` for the second alpha.
5. Check the installed version, the release link, the archived record and both README entry points. Report discrepancies with the exact artifact and revision.

### Check local release files

After the Java build and the [browser package check](browser-rendering.md#test-and-package),
stage the same four files used by the release workflow. The following
commands run offline from the repository root and use a new directory.

```sh
set -eu
version=0.1.0-alpha.3
assets=$(mktemp -d "$PWD/target/release-XXXXXX")
cp "target/afp-$version.jar" "target/carstenhammer-afp-$version.tgz" "$assets/"
cp pom.xml "$assets/afp-$version.pom"
(cd target/viewer && zip -qr "$assets/afp-demo-$version.zip" .)
python3 tools/check-release.py "$version" "$assets"
(cd "$assets" && sha256sum -- * > SHA256SUMS && sha256sum -c SHA256SUMS)
```

The [offline checker](../tools/check-release.py) matches the version,
metadata and licenses to this checkout and compares the npm files byte
for byte with their counterparts in the demo. Only the demo includes the
three generated documents. Local hashes identify this build. The release
workflow uses its own tested artifacts and generates fresh checksums.

## Repository operations

Report vulnerabilities through the [private channel](../SECURITY.md).
The [metadata helper](../tools/configure-github.sh) changes the description,
topics and automatic deletion of merged branches. It requires administrator
access. Review its settings before using it. It is unnecessary for building,
testing or installing the library.

The repository became public on 26 December 2026. The [dated inspection](publication-review.md)
records the scope and limits of the checks at that time.
