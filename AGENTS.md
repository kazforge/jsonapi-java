# Repository guide

## Scope and ownership

This repository owns the JSON:API Java library. Start with the affected module in the
[module map](README.md#modules). [Gradle settings](settings.gradle.kts) define build membership.
Keep unrelated cleanup out of scope.

## Where to find contracts

Module READMEs list entry points and `package-info.java` explains package invariants.
For adapter fixtures and the corpus, see the [Jackson 3 fixture guide](jsonapi-java-jackson3/README.md#test-fixtures).

Use [architecture](docs/architecture.md) for cross-module contracts, [conformance](docs/conformance.md)
for current JSON:API support, and [ADRs](docs/adr/README.md) for decision rationale.

## Engineering principles

- Prefer the smallest readable solution using standard APIs or framework features. Before adding
  custom machinery or infrastructure, show which requirement the standard solution cannot meet.
- Look for code to delete first when refactoring. Reuse logic where it stays clear and preserves
  behavior. Add abstractions only for a demonstrated need.
- Use braces for every control structure. Preserve supported public behavior unless the task calls
  for a contract change. Cover changed behavior with focused tests where appropriate.

## Verification

Use JDK 21 and the committed Gradle wrapper. To run one spec:

```bash
./gradlew :<module>:test --tests '<spec FQCN>'
```

The [contributor guide](CONTRIBUTING.md#check-your-change) gives the full local check for source or build changes:

```bash
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew clean build
```

For documentation-only changes, check headings, links, and affected examples. Skip Gradle.
CI owns the full set of required checks. Keep those checks and dependency verification enabled.
For dependency updates, follow the [checksum procedure](CONTRIBUTING.md#dependency-verification)
and preserve entries used only by IntelliJ or the dependency graph job.

## Documentation

Use plain English. Lead with the reader's task or result and use concrete examples where helpful.
Public Javadoc covers constraints, surprising behavior, and relevant error, ownership, and null
semantics. Use parameter tags that add information. Internal comments explain why.

Give each fact one home and link to it. The README gives orientation and setup, the
[user guide](docs/site/index.md) teaches usage, Javadoc defines API contracts, and tests prove behavior.
Remove stale duplication. Preserve useful rationale, runnable examples, and release automation
markers. Internal fixes usually need no documentation change.

## Boundaries

- Applications own endpoints, authorization, persistence, query execution, and applying updates.
- Core has no functional third-party runtime dependencies. The neutral API has no Jackson imports.
  The adapter owns Jackson integration. See [module dependencies](docs/architecture.md#modules-and-dependency-direction).
- Preserve absent members, explicit JSON `null`, and present-empty values as distinct wire states.
  For data and linkage, sealed model variants represent explicit null and Java null means absence.
  See [document representation](docs/adr/002-document-representation.md) and [nullness](docs/adr/008-jspecify-nullness.md).
- Packages named `internal` fall outside the [supported public API](docs/architecture.md#public-api-ownership),
  even when their types are public.
- Get maintainer authorization before merging or releasing.
