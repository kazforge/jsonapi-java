# Architecture Decision Records

These records explain why the library is designed this way. The decisions still apply unless
an entry below names a later change. See the
[architecture overview](../architecture.md) for how it works today or the
[documentation index](../README.md) for other guides.

- [ADR-001: Document Codec as the Product Boundary](001-product-boundary.md)
- [ADR-002: Preserve JSON:API Wire States](002-document-representation.md)
- [ADR-003: Strict Construction and Aggregate Validation](003-validation-and-immutability.md)
- [ADR-004: Configured Jackson Is the Mapping Authority](004-jackson-integration.md)

  Configured Jackson remains authoritative. [ADR-016](016-jackson-3-only-product-scope.md) ended the parity requirement.
- [ADR-005: Separate Linkage from Inclusion](005-domain-mapping-and-inclusion.md)

  The mapping rules still apply. [ADR-016](016-jackson-3-only-product-scope.md) moved their implementation into the adapter.
- [ADR-006: Document-First Deserialization](006-read-boundary.md)
- [ADR-007: Optional Adapter Modules](007-module-boundaries.md)

  Module isolation still applies. [ADR-016](016-jackson-3-only-product-scope.md) replaced the two-adapter layout.
- [ADR-008: JSpecify Nullness](008-jspecify-nullness.md)
- [ADR-009: Architectural Tests for Module Boundaries](009-architectural-tests.md)
- [ADR-010: Presence-Aware Resource PATCH Binding](010-resource-patch-binding.md)

  The presence rules still apply, with the wrapper and ordinary-attribute additions recorded in the amendment.
- [ADR-011: Distinct Whole-Object Meta Locations](011-flat-whole-object-meta-mapping.md)

  The meta rules still apply in Jackson 3. [ADR-016](016-jackson-3-only-product-scope.md) retired the other implementation.
- [ADR-012: Major-Neutral Level-1 Application API Contract](012-level-one-application-api-contract.md)

  The neutral API still applies with the Jackson 3 implementation from [ADR-016](016-jackson-3-only-product-scope.md) and the additions in [ADR-017](017-successful-binding-source-attribution.md).
- [ADR-013: KazForge Namespace and Maven Group](013-kazforge-namespace.md)

  The namespace still applies. The pre-1.0 cutover is historical.
- [ADR-014: Unified Release Train and Version Semantics](014-unified-release-train.md)

  The unified train continues past 1.0. The pre-1.0 bump rules record release history.
- [ADR-015: Share Mapping Semantics, Keep Native Wire Codecs](015-responsibility-based-mapping-and-native-wire-codecs.md)

  Superseded by [ADR-016](016-jackson-3-only-product-scope.md).
- [ADR-016: Jackson 3-Only Product Scope](016-jackson-3-only-product-scope.md)
- [ADR-017: Exact Successful-Binding Source Attribution](017-successful-binding-source-attribution.md)
