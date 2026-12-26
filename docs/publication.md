# Public repository maintenance

The repository became public on 26 December 2026. Anonymous cloning and the active main branch ruleset were verified after the transition. Private vulnerability reporting, secret scanning and push protection were enabled. The checklists below are reusable procedures.

This guide separates repository preparation from changing visibility. The setup command below does not publish code, create releases or change access.

## Project comparison

The review covered the default branches and repository settings of four related projects. Each uses a description, topics, Dependabot and citation metadata. Three automatically delete merged branches. AFP adopts the following patterns.

| Project | Practice carried over |
| --- | --- |
| [Photographer](https://github.com/carstenartur/Photographer) | A runnable first workflow and a private security contact |
| [Taxonomy](https://github.com/carstenartur/Taxonomy) | German entry point alongside the English README |
| [Regelsuche](https://github.com/carstenartur/Regelsuche) | Separate user workflows and developer instructions |
| [sandbox](https://github.com/carstenartur/sandbox) | CI status and automated dependency maintenance |

Use evidence-backed badges only. Add a release number or DOI to CITATION.cff when one exists.

See the [dated inspection results](publication-review.md) for the history, artifact inventory and limits of the checks.

## Administrator setup

With an authenticated GitHub CLI and repository administration rights, run `bash tools/configure-github.sh` from the repository root. Check the printed description, topics, automatic branch deletion and unchanged visibility. Keep issues enabled for the two issue forms. Use the versioned documentation as the single source of instructions.

## Before changing visibility

- [ ] Review all refs, history, PRs, issues, logs, Actions artifacts and release assets for credentials, personal information, internal paths and restricted content. Scan history for secrets and rotate any exposed credentials. A clean checkout alone is insufficient.
- [ ] Verify rights to all fixtures, fonts, dependencies and generated output. Review [provenance](provenance.md). Check the MIT notice and dependency inventory from `mvn dependency:tree`.
- [ ] Verify a clean build and the README example on JDK 25. Check all applicable workflows and their artifacts. Confirm the security contact works.
- [ ] Review fork permissions, Actions token defaults and contributor approval settings. Use read-only tokens for tests. Keep secrets out of untrusted builds.
- [ ] Configure a main branch ruleset where available. Require pull requests and the always-running Java CI verify job. Block force pushes and deletion. Keep path-filtered jobs conditional so documentation-only changes can merge.
- [ ] Obtain explicit authorization before changing visibility. Review GitHub’s visibility warning with the owner.

## At public launch

- [ ] Enable private vulnerability reporting, dependency alerts, security updates, secret scanning and push protection where available. Verify the reporting link from a non-maintainer account.
- [ ] Test anonymous cloning, documentation links, badges and issue forms. Monitor the first dependency pull requests.
- [ ] For a separate binary release, choose a version, update citation metadata and compatibility notes, tag the verified revision and provide checksums and licensing information. No package is published by the sample build.
