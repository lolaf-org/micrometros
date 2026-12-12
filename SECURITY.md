# Security policy

## Reporting a vulnerability

**Do not open a public issue.** Use GitHub's private reporting:
[**Report a vulnerability**](https://github.com/lolaf-org/micrometros/security/advisories/new). It is visible only to
the maintainer until an advisory is published.

Please include the Micrometros version, the JDK, the exporters in use, whether it runs in containers, and enough detail
to reproduce it. Micrometros is maintained by one person: expect an acknowledgement within a week, and a fix released as
soon as one exists rather than on a schedule. You will be credited in the advisory unless you ask not to be.

## Supported versions

Fixes go to the latest released version. There are no maintenance branches.

## Scope

Two things are documented behaviour, not vulnerabilities:

- **The other users of a machine may be able to read the files in shared memory**, which hold the names, tags and values
  of your metrics. [Operations](docs/operations.md#the-files) says how to prevent it.
- **The consumer application's pages need no password**, as is usual for metrics: do not expose its port beyond the
  network that scrapes it.
