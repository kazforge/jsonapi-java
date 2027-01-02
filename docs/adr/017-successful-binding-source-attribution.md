# ADR-017: Exact Successful-Binding Source Attribution

**Status:** Accepted
**Date:** 2026-11-16

## Context

After binding a create or typed PATCH DTO, applications may need to attribute a logical Java
property path to the request. DTO values cannot establish wire presence: defaults, null handling,
custom conversions, and later mutation may change them. Construction-failure diagnostics are
best-effort explanations and can name absent creator inputs; they are not proof that a value was supplied.

Configured Jackson already owns the effective names, targets, conversion, and structured shapes.
A second mapping service would duplicate that authority and would not establish request-local presence.

## Decision

Version [0.5.0](../../CHANGELOG.md#050-2026-11-20) added `readCreateWithSources`,
`readPatchWithSources`, and `bindPatchWithSources` alongside the DTO-only operations on the
[neutral API](012-level-one-application-api-contract.md). These methods return a
[`BoundResource<T>`](../../jsonapi-java-api/src/main/java/com/kazforge/jsonapi/mapping/BoundResource.java)
with the bound `resource()` and `source(List<String>)`. `BindingSource` reports wire presence and
carries a `MappingLocation` only for supplied values.

Paths contain raw logical property names and, where proven, canonical decimal array/list indices.
An empty path denotes `/data`. Presence/optional wrappers are transparent; adapting a validator path
must use node/type information rather than dropping arbitrary properties named `value`.

Attribution is exact-only:

- Present null and present non-null describe wire state, independently of conversion.
- Known omission means a bindable mapped member is absent from its supplied containing object.
- Unknown, ambiguous, opaque, and unsupported correspondence is unresolved. Descendants of an
  omitted/null parent are unresolved; the parent itself remains queryable.
- Locations are document-relative, escaped, and address actually supplied values. A failed lookup
  never silently falls back to an ancestor.

After successful binding, capture an immutable snapshot of names, presence, and pointers. Use the
resolved mapping and effective deserialization shapes to inspect supplied structures. The snapshot
uses no DTO values and runs no extra binding or conversion. The PATCH bind operation accepts an
already validated document without parsing or validating it again.

Ordinary beans and proven stock ordered containers can be traversed for attribution even when PATCH
treats their value as an atomic replacement. Custom conversion and unsupported container correspondence
remain opaque. Relationship paths address linkage. A `RelationshipLinkage` wrapper can point to
an identifier's whole meta object. Its descendants are unresolved because conversion can change
their correspondence with the input.

New facet methods have explicit unsupported defaults for external implementors. The Jackson runtime
overrides them; a default must not bind a DTO and pretend that empty/unresolved metadata is supported
attribution.

## Consequences

- Framework integrations can consume neutral request-local attribution without Jackson internals,
  Spring, HTTP, or Jakarta Validation dependencies in the library.
- DTO-only operations do not collect sources. Source lookup does not perform conversion and is
  independent of later DTO mutation.
- Exactness intentionally takes priority over coverage of aliases, custom transformations, maps,
  and unproven positional correspondence. Applications may explicitly query a meaningful ancestor.
- Input omission is not update policy: a missing nested property of an atomic replacement may still
  need full-object validation. Recursive presence-aware semantics remain those of
  [ADR-010](010-resource-patch-binding.md).
- Document-read, validation, and mapping failures keep their exception types, ordering, and diagnostic
  pointers. Only successful source lookup guarantees an exact pointer to a supplied value.
- Public guide examples ship with the software release that adds the API, not as a documentation
  revision of an older release.
