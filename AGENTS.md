# Repository guide

## Scope and contracts

Start in the affected module from the [module map](README.md#modules).
[Gradle settings](settings.gradle.kts) define build membership.
Use the module README for entry points, `package-info.java` for package invariants,
and [conformance](docs/conformance.md) for current JSON:API support.
For adapter test data, see the [fixture guide](jsonapi-java-jackson3/README.md#test-fixtures).

## Engineering

- Prefer the smallest readable solution using standard APIs or framework features. Explain the
  specific gap before adding a workaround or infrastructure.
- Look for code to delete first when refactoring. Reuse logic where it stays clear and preserves
  behavior. Add abstractions only for a demonstrated need.
- Always use braces for control structures. Preserve supported public behavior unless the task
  calls for a contract change. Use focused tests to verify behavior changes.

## Verification

See the contributor guide for [setup](CONTRIBUTING.md#set-up) and
[full local checks](CONTRIBUTING.md#check-your-change). For a single spec, run
`./gradlew :<module>:test --tests '<spec FQCN>'`.

Local builds are token-free. Sonar runs in [Java CI](.github/workflows/build.yml).
For Markdown-only changes, review headings, links, and affected examples. Skip Gradle.
Keep required CI checks and [dependency verification](CONTRIBUTING.md#dependency-verification) enabled.

## Documentation

Use plain English and lead with the reader's task. Public Javadoc states the contract, including
surprising behavior, constraints, errors, ownership, and null semantics. Internal comments explain why.
Give each fact one canonical home. The [documentation index](docs/README.md) shows where to put it.
Link to existing explanations and preserve useful rationale, runnable examples, and release markers.

## Boundaries

- Keep application policy outside the library. See the [system boundary](docs/architecture.md#system-boundary).
- Keep Core free of functional third-party runtime dependencies and the neutral API free of Jackson imports.
  See [module dependencies](docs/architecture.md#modules-and-dependency-direction).
- Keep absence, explicit JSON null, and present-empty values distinct.
  See the [wire states](docs/adr/002-document-representation.md#decision) and
  [nullness rules](docs/adr/008-jspecify-nullness.md#decision).
- Keep `internal` packages outside the [supported API](docs/architecture.md#public-api-ownership).
- Get maintainer authorization before merging or releasing.
