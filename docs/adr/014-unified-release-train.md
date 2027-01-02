# ADR-014: Unified Release Train and Version Semantics

**Status:** Accepted
**Date:** 2026-09-18

## Context

Before the first public release, the project needed a versioning policy for the artifacts built
from one root version. [ADR-013](013-kazforge-namespace.md) already defined the Maven group and
Java package base.

## Decision

### One unified release train

All publishable artifacts in this repository inherit the root `version` from
[`gradle.properties`](../../gradle.properties) and release together, even if an individual artifact
has no changes. The first public release was
[0.2.0](../../CHANGELOG.md#020-2026-10-08). The train moved to the
[five current artifacts](016-jackson-3-only-product-scope.md#decision) in 0.3.0 and continued
through [1.0.0](../../CHANGELOG.md#100-2026-12-08) into stable releases.

The artifacts share a build and are designed to work together. Using one version lets consumers
upgrade them together and avoids coordinating separate artifact releases. Supported dependency
versions are part of the compatibility policy. The Spring companion has its own release train.

### No BOM

The decision to ship without a Maven BOM applied to the first public release and to 1.0, and
still applies. With one version for all artifacts, a BOM would add another publication without
adding version information. If a later decision introduces a BOM under this release model, it
shares the train version.

### Conventional Commits → version bumps

Releases use [Conventional Commits](https://www.conventionalcommits.org/) with these project rules:

| Commit change | Release effect |
|---------------|----------------|
| `feat` | Minor release |
| `fix` or `perf` | Patch release |
| `revert` without a breaking-change marker | Patch release |
| `refactor`, `docs`, `test`, `build`, `ci`, `chore`, and similar internal-only changes | No release by default |
| `!` in the commit header or a `BREAKING CHANGE:` footer | Breaking change (see below) |

Internal-only types do not trigger a release unless they carry an explicit breaking-change marker
or are intentionally reclassified as user-visible `fix` or `feat` work. Release-please also lists
`deps` in the Dependencies section and treats a non-breaking `deps` commit as a patch. Use `fix` for
Renovate vulnerability-alert updates, as described in [Contributing](../../CONTRIBUTING.md#open-a-pull-request).
A breaking-change marker on a revert follows the breaking-change rules below. Release automation does not infer what kind of
change was reverted.

### Breaking-change semantics

- **Before 1.0:** a breaking change increments the **minor** version. Breaking changes must not be
  shipped in a patch release.
- **From 1.0 onward:** a breaking change increments the **major** version. Supported public API
  removals should normally be preceded by deprecation in at least one minor release before the next
  major, except where an urgent correctness or security issue makes that impractical; such an
  exception must be called out in the release notes.

### Release notes and changelog semantics

Release notes and the changelog must surface breaking changes explicitly and group user-visible
features and fixes. Internal-only commits may be omitted from user-facing notes.

### What this record does not own

The [release guide](../release.md) describes the release PR, tag, signing, publication, snapshot,
and dependency-baseline checks. The [release-please configuration](../../release-please-config.json)
applies this policy to one root release package.

## Consequences

- Consumers track one version for all `com.kazforge:jsonapi-java-*` artifacts and can upgrade the
  whole set together.
- Pre-1.0 minor releases may contain breaking changes; a 0.x patch release never does. This is the
  documented, deliberate pre-1.0 posture and is surfaced in release notes.
- Release automation derives versions mechanically from the bump and breaking-change rules above;
  per-artifact version variance is never introduced.
- Moving to independent trains, adding a BOM, or bringing Spring into the Core train requires a
  new ADR.
