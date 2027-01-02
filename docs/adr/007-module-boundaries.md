# ADR-007: Optional Adapter Modules

**Status:** Accepted
**Date:** 2026-07-26

## Context

Document-model consumers should not acquire Jackson or Spring transitively, domain classes should
not depend on web frameworks, and query parsing is useful outside transport integrations.
Applications should be able to use these pieces without bringing in a JSON runtime.

## Decision

Keep the document model and validation in `jsonapi-java-core` and mapping annotations in
`jsonapi-java-annotations`. Both are usable without third-party runtime dependencies.
`jsonapi-java-api` defines the backend-neutral contracts described in
[ADR-012](012-level-one-application-api-contract.md). A separate adapter implements those contracts.
Query parsing belongs in the optional, Jackson-neutral `jsonapi-java-query`.

Framework integrations are separate projects. They can depend on the library's public contracts
without introducing framework dependencies into the library.

[Gradle settings](../../settings.gradle.kts) define build membership. The
[module dependency table](../architecture.md#modules-and-dependency-direction) lists current project
dependencies. Public coordinates follow [ADR-013](013-kazforge-namespace.md).

## Change in 0.3.0

Jackson 2 and Jackson 3 originally had separately compiled native adapters without runtime-major
detection. Both depended on API, annotations, core, and the shared `jsonapi-java-mapping` module
described in [ADR-015](015-responsibility-based-mapping-and-native-wire-codecs.md). That module
depended on API and was published for the adapters' use.

[ADR-016](016-jackson-3-only-product-scope.md) retired the Jackson 2 and standalone mapping artifacts
in 0.3.0. Jackson 3 now contains the mapping implementation and its native codec in separate internal
packages. The dependency boundaries for the other modules still apply.

## Consequences

- Consumers choose the modules they need. The document model, query parser, and public application
  contracts can be used without depending on Jackson.
- Separate artifacts let the build and architecture tests enforce dependency boundaries.
