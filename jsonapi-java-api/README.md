# jsonapi-java-api

<!-- x-release-please-start-version -->
Backend-independent application contracts and values implemented by the configured Jackson 3
runtime. This module defines contracts and values; it has no standalone Jackson
runtime. User workflows belong to the [public guide](https://jsonapi.kazforge.com/core/0.10.0/getting-started/).
<!-- x-release-please-end -->

## Packages and entry points

| Package | Responsibility |
|---------|----------------|
| [`com.kazforge.jsonapi`](src/main/java/com/kazforge/jsonapi/package-info.java) | Supported-package overview and cross-package invariants |
| [`com.kazforge.jsonapi.api`](src/main/java/com/kazforge/jsonapi/api/package-info.java) | Level-1 [`JsonApi`](src/main/java/com/kazforge/jsonapi/api/JsonApi.java) root and resource, relationship, document, and PATCH facets |
| [`com.kazforge.jsonapi.document`](src/main/java/com/kazforge/jsonapi/document/package-info.java) | Document read contexts, primary-data kind, and write envelope |
| [`com.kazforge.jsonapi.mapping`](src/main/java/com/kazforge/jsonapi/mapping/package-info.java) | Mapping, provenance, decoration, typed-envelope, registry, and identifier-meta contracts |
| [`com.kazforge.jsonapi.patch`](src/main/java/com/kazforge/jsonapi/patch/package-info.java) | Presence, command, change, and structured PATCH contracts |
| [`com.kazforge.jsonapi.representation`](src/main/java/com/kazforge/jsonapi/representation/package-info.java) | Include/fieldset selection and application policy |
| [`com.kazforge.jsonapi.diagnostic`](src/main/java/com/kazforge/jsonapi/diagnostic/package-info.java) | Stable codec/mapping diagnostics and locations |

Each package's documentation owns its invariants. The packages carry backend-independent contract
and value shapes only: configured Jackson in the Jackson 3 adapter derives the observable property
semantics, and mapping implementation lives in the unsupported internal mapping package of
[`jsonapi-java-jackson3`](../jsonapi-java-jackson3/README.md).

## Level-1 contract

`JsonApi` groups ordinary resource, linkage-document, raw-document, and PATCH operations. Advanced
major-specific readers, writers, mapping/binding, parameterized Jackson types, and heterogeneous
typed envelopes remain adapter capabilities. [ADR-012](../docs/adr/012-level-one-application-api-contract.md)
owns that split.

Single-resource writes additionally offer `writeNullableOne`: a null resource emits explicit
`data: null`, and the mandatory declared `Type` keeps complete generic type information and governs
present-value assignability, include-path validation, and primary sparse-fieldset validation. A
present resource uses the ordinary typed write path. The new methods default to explicit unsupported
behavior for existing custom implementations.

Create and typed PATCH binding additionally offer `readCreateWithSources`, `readPatchWithSources`,
and non-revalidating `bindPatchWithSources` on the existing facets. They return
[`BoundResource<T>`](src/main/java/com/kazforge/jsonapi/mapping/BoundResource.java): the DTO plus
request-local lookup by logical Java property-name/index segments. Only actually supplied values
have exact document-relative locations; known omission and unresolved attribution stay distinct.
[`BindingSource`](src/main/java/com/kazforge/jsonapi/mapping/BindingSource.java) owns wire-presence
semantics, independently of validation and PATCH replacement policy. DTO-only APIs are unchanged.
Source attribution is unsupported by default for existing custom implementations.
For create reads, the optional [`CreateIdPolicy`](src/main/java/com/kazforge/jsonapi/api/CreateIdPolicy.java)
argument controls whether a client may supply the primary persistent ID. `ALLOW` delegates to the
existing source-aware operation by default; custom runtimes must implement `REJECT` to support it.

## Boundary

- No production signature imports `tools.jackson.*`, `com.fasterxml.jackson.*`, or a major-specific
  adapter package.
- This artifact ships only supported contract packages. Mapping and native wire/codec helpers live
  in Jackson 3's distinct internal packages; neither may appear in supported public signatures per
  [ADR-016](../docs/adr/016-jackson-3-only-product-scope.md).

See the [architecture overview](../docs/architecture.md) and
[conformance checklist](../docs/conformance.md).
