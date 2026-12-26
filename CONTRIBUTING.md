# Contributing to AFP for Java

Start with the [developer guide](docs/developer-guide.md). For a new field or font profile, describe one concrete document behavior and cite the public specification section. Discuss large API changes in an issue before implementation.

1. Branch from main. Keep each pull request focused on a behavior that can be reviewed and tested independently.
2. Write a synthetic reproducer and a failing regression test. Cover invalid inputs as well as successful decoding. Preserve streaming and allocation limits.
3. Run `mvn -B clean verify` on JDK 25. Check [examples](docs/user-guide.md) and update the compatibility table or resource reference if behavior changes.
4. Explain the observed difference, evidence, remaining limitations and test environment in the pull request. Wait for applicable CI checks.

Contribute only material you can license under MIT. Document the origin of examples and any external reference outputs. Keep licensed fonts, confidential documents, vendor code and specification scans out of the repository. See [provenance](docs/provenance.md), the [code of conduct](CODE_OF_CONDUCT.md) and [private reporting guidance](SECURITY.md).
