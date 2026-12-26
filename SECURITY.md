# Security policy

During development, security fixes target the main branch. There are no maintained release branches yet.

## Report privately

Use [GitHub private vulnerability reporting](https://github.com/carstenartur/afp/security/advisories/new) when enabled. If unavailable, contact Carsten Hammer directly using the email in [the maintainer’s security contact instructions](https://github.com/carstenartur/Photographer/blob/main/SECURITY.md). Include AFP in the subject. Avoid public issues, discussions and pull requests for unpatched vulnerabilities.

Include the revision, JDK, operating system, resource limits, expected behavior, observed impact and minimal synthetic reproduction steps. Agree on a secure channel before sending sensitive files. Never send customer print jobs or licensed fonts. Coordinate disclosure with the maintainer while a fix and regression test are prepared.

## Processing untrusted files

Treat streams, compressed images and embedded fonts as untrusted. Use a separate low-privilege process with memory, CPU, time and output limits, no network and an isolated working directory. Allowlist external fonts. Keep the JDK and dependencies current. Treat SVGs, diagnostics and CI artifacts as potentially sensitive. Parser limits alone cannot bound the work of every image or font decoder.
