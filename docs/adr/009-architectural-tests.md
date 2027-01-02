# ADR-009: Architectural Tests for Module Boundaries

**Status:** Accepted
**Date:** 2026-07-29

## Context

Gradle controls artifact dependencies, but it cannot prevent production code from referring to an
unintended type already present on a compile or test classpath. Compilation also cannot express the
package responsibility DAGs inside core and the Jackson 3 adapter.

## Decision

Use ArchUnit as a `testImplementation`-only dependency where package or type boundaries need
executable enforcement. It is the repository-wide tool for those checks; do not replace it with
source-import or classpath scanners, and never publish it as a runtime dependency.

Architecture specifications enforce allowlists for the neutral API, the Jackson 3 adapter,
shared fixtures, and query parsing, following [ADR-016](016-jackson-3-only-product-scope.md).
In particular:

- neutral production code stays free of Jackson and adapter implementation dependencies;
- the Jackson 3 adapter uses native `tools.jackson.*` types and supported lower-layer contracts;
- sibling modules do not depend on `core.internal`;
- supported neutral contracts are not redeclared by the Jackson 3 adapter, and internal
  implementation types do not leak through supported public signatures;
- shared fixtures contain passive application-shaped data and resources, plus a neutral resource
  loader. This includes the carriers in `com.kazforge.jsonapi.fixtures.contract`. Characterization
  specs, assertions, and test orchestration live in the Jackson 3 test source set, which also owns
  the fixture architecture checks.

The neutral API artifact owns supported contracts. [ADR-016](016-jackson-3-only-product-scope.md)
places mapping orchestration and token codecs in separate internal packages in the adapter.

In Core, aggregate validation may depend on model, internal, and validation packages. The model
may depend on internal and validation packages, and internal may depend on validation. Dependencies
cannot point back up. Gradle declares project dependencies. ArchUnit checks which production
types can depend on each other.

Within the Jackson 3 adapter, the public composition root may depend on adapter
mapping contracts and both internal packages. Adapter mapping contracts do not depend on composition
or internals; internal mapping and codecs do not depend back on composition or on each other.
Codecs also do not depend on adapter mapping contracts. Same-package recursive models are allowed,
so there is no blanket cycle ban.

Each package selector must match production classes so a rule cannot pass by checking nothing.
Update this ADR and the enforcing specification together when an allowlist or dependency rule changes.

## Consequences

- `./gradlew clean build` fails near the module that violates a protected boundary.
- Contributors treat failures as architecture violations, not tests to weaken without a decision
  change.
- Exact package inventories stay in the module-owned architecture specifications rather than this
  rationale record.
