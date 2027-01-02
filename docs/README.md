# Documentation

| If you need to… | Start here |
| --- | --- |
| Set up the project or check a change | [Contributing](../CONTRIBUTING.md) |
| Find a module and its entry points | [Module map](../README.md#modules) and the module READMEs |
| Understand how the modules work together | [Architecture](architecture.md) |
| Check support for a JSON:API feature | [Conformance](conformance.md) |
| Check the contract for a public Java type | [Javadoc](site/api-reference.md) |
| Understand the project's scope | [Vision](vision.md) |
| Find the reasoning behind an architectural decision | [Decision records](adr/README.md) |
| Prepare or verify a release | [Release guide](release.md) |
| Report or triage a security issue | [Vulnerability reporting](../SECURITY.md) and [maintainer security guide](security.md) |
| Find repository instructions for agents | [Repository guide](../AGENTS.md) |

## Edit a public page

Edit the [user guide source](site/) in this repository. Add new pages to [`site/nav.yml`](site/nav.yml)
and keep `index.md` first. Use relative links between guide pages and check links and assets under
`/core/<version>/`. Keep repository maintenance instructions in the documents above.

[`jsonapi-docs`](https://github.com/kazforge/jsonapi-docs) assembles, validates, and deploys the
[public guide](https://jsonapi.kazforge.com/) and maintains the portal's discovery files. Its README
explains how to preview the site. See the [release guide](release.md) for how this repository
publishes guide snapshots and revisions.
