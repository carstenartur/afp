# Pre-publication review · 26 December 2026

Scope is the repository at main commit `6c63117fd90d0d1c384b382e7c8b67c6498cc7ee` and the other visible branch tips at inspection time. The review did not change visibility or remove historical data.

| Surface | Inspection | Result |
| --- | --- | --- |
| Git history | Walked all parents from 24 branch tips. Checked messages and patches from 403 distinct commits covering 206 paths. Compared patch line counts with change counts. | No missing patches or binary font and AFP fixtures. No credential pattern matches. Address-like matches pointed to GitHub. No tags or releases at inspection. |
| Issues and pull requests | Checked 22 descriptions and queried issue and review comments. | No flagged description or returned comment. |
| Actions | Downloaded 96 retained ZIP archives, verified GitHub SHA-256 digests and read 1,555 members with ZIP integrity checks. Scanned 619 distinct payloads and the 96 associated job logs. | No matching private keys, common access tokens or credential URLs. No unsafe archive paths. |
| Font evidence | Checked PDF text and font references, AFP font object identifiers and separate font files. | Synthetic reference text. PDF font names included Helvetica and Liberation Sans. Some generated PDFs embed font subsets. Keep these out of source and release packages. |
| Profiling | Read ten JFR recordings containing 873,640 events. Checked initial environment variable names for credential indicators. | No credential-bearing variable names identified. New runs upload derived reports only, with seven-day retention. |
| Repository | Checked metadata, visibility and maintenance settings. | Private, topics and description set. Merged branch cleanup, Dependabot alerts and grouped security updates enabled. |

The archive inventory comprised 65 FOP reference bundles, 21 streaming comparisons and ten profiling bundles. The tests use generated input. The workflow that embeds system Unicode fonts uses a temporary directory outside the uploaded corpus.

## Interpretation and repeatability

This is a pattern-based review, not a guarantee of absence. It covers reachable commits and retained artifacts at the stated snapshot. It does not cover deleted refs, expired archives, unrelated workflow logs, arbitrary encoded secrets or every pixel in raster output. Commit authorship metadata remains part of Git history. Do not copy raw reports or recordings into public release assets.

Before a visibility change, compare branch tips and new artifacts against the reviewed snapshot. For a repeat review, enumerate all refs and walk parent SHAs once each. Inspect additions and deletions, scan commit messages, account for binary files separately and review any skipped patches. Verify archive digests before inspecting contents, avoid executing extracted files and inspect profiles with the JDK recording reader. Report only redacted findings. See the [launch checklist](publication.md).
