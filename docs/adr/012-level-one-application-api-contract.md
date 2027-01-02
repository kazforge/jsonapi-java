# ADR-012: Major-Neutral Level-1 Application API Contract

**Status:** Accepted
**Date:** 2026-09-04

## Context

The adapter APIs let callers use codecs, mapping, binding, typed envelopes, and PATCH directly.
Most applications need complete operations instead of coordinating each step themselves.
Framework integrations also need a contract they can use without depending on Jackson.

## Decision

`jsonapi-java-api` owns a narrow neutral operation contract in
`com.kazforge.jsonapi.api`. Its `JsonApi` root exposes four facets:

- resources: strict homogeneous resource reads, single/collection writes, typed document results,
  and create/update document authoring;
- relationships: strict to-one, explicit-null, and to-many linkage documents;
- documents: raw validated document operations with explicit semantic read context where inference
  would be unsafe;
- patches: conventional typed `PatchPresence<T>` binding and the explicit lower-level
  `PatchCommand<T>` projection.

The neutral interfaces use Java and library types. They carry no Jackson or Spring types and
introduce no HTTP policy. Callers can supply a `java.lang.reflect.Type` where a neutral operation
supports a generic resource type. They must specify the document shape or resource target when
the operation cannot infer it safely.

Both Jackson adapters originally implemented Level 1. [ADR-016](016-jackson-3-only-product-scope.md)
retired the Jackson 2 implementation in 0.3.0. The API remains independent of Jackson.
The Jackson 3 adapter exposes native `JavaType` control, heterogeneous registry-backed envelopes,
and direct mapping, binding, and codec operations.

Create and typed PATCH can opt in to source attribution under
[ADR-017](017-successful-binding-source-attribution.md).

The contract preserves these architectural boundaries:

- configured Jackson owns property discovery, names, visibility, mix-ins, creators, and ordinary
  Java conversion;
- `id` and `lid` are separate protocol roles with no fallback or persistence interpretation;
- ordinary relationships follow [ADR-005](005-domain-mapping-and-inclusion.md): emitted mapped
  relationships contain linkage, while links-only and meta-only forms stay at the document layer;
- decoration only adds links to existing mapped resources and relationships;
- representation selection is operation-scoped, policy is runtime/application-scoped, and
  sparse-fieldset provenance remains on `MappedDocument` for the writer to consume;
- create/update authoring delegates to core validation rather than restating its rules;
- typed and low-level PATCH operate on validated update documents, do not read `included`, and take
  identity from `id`, not `lid`;
- validation, document-read, and mapping exception families remain distinct; the facade introduces
  no unified exception model.

## Consequences

- Applications use the four operation groups directly. Framework integrations can depend on the
  same interfaces and let the application configure the runtime.
- Relationship helpers read and write linkage with strict cardinality. Use the document facet for
  top-level document members.
- The [API module README](../../jsonapi-java-api/README.md) explains when to use each operation and
  links to Javadoc for exact contracts.
