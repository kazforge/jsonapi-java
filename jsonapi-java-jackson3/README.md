# jsonapi-java-jackson3

Native Jackson 3 implementation of the major-neutral Level-1 JSON:API contract, plus advanced
document codec, mapping, flat binding, typed-envelope, and PATCH capabilities.

<!-- x-release-please-start-version -->
User setup and examples belong to the [public guide](https://jsonapi.kazforge.com/core/1.3.0/getting-started/).
<!-- x-release-please-end -->

## Jackson support

The minimum supported and published dependency baseline is **Jackson 3.1.7** for
`jackson-databind`, on the sustainable **3.1 LTS line**. Consumer or framework dependency management
may select newer compatible Jackson 3 versions.

The separate current-test Jackson 3 version reference lives in the
[version catalog](../gradle/libs.versions.toml). Renovate maintains that reference without raising
the published minimum. See
[dependency-baseline acceptance](../docs/release.md#dependency-baseline-acceptance) for minimum and
current test runs and the [dependency policy](../docs/architecture.md#public-api-ownership) for publication and
framework boundaries.

## Packages

| Package | Responsibility |
|---------|----------------|
| [`com.kazforge.jsonapi.jackson3`](src/main/java/com/kazforge/jsonapi/jackson3/package-info.java) | Public configured runtime, factory, codec, mapping/binding, typed-envelope, and PATCH entry points |
| [`com.kazforge.jsonapi.jackson3.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/package-info.java) | Public [`RelationshipLinkageMapper`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/RelationshipLinkageMapper.java) and [`ResourceDescription`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/ResourceDescription.java) contracts |
| [`com.kazforge.jsonapi.jackson3.internal.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/internal/mapping/package-info.java) | Mapping orchestration, binding, PATCH, and configured Jackson mechanics; unsupported API |
| [`com.kazforge.jsonapi.jackson3.internal.codec`](src/main/java/com/kazforge/jsonapi/jackson3/internal/codec/package-info.java) | Self-contained token codec and wire-helper implementation; unsupported API |

The [`internal.mapping` package map](src/main/java/com/kazforge/jsonapi/jackson3/internal/mapping/package-info.java)
groups entry points for definition/introspection, writes, inclusion, reads, PATCH, and shared mechanics.
These collaborators stay together to preserve package-private access, not to impose additional layers.

## Runtime entry point

[`JsonApiJackson3`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) creates the
configured [`Jackson3JsonApi`](src/main/java/com/kazforge/jsonapi/jackson3/Jackson3JsonApi.java)
runtime implementing neutral [`JsonApi`](../jsonapi-java-api/README.md). Its builder owns
application-lifetime collaborators/policy; request selection and envelopes remain per operation.

Only create reads (`readCreate` and `readCreateWithSources`) accept DTOs without an identity role.

Create reads and typed PATCH support `WithSources` and capture sources without rebinding. The
[`BoundResource` Javadoc](../jsonapi-java-api/src/main/java/com/kazforge/jsonapi/mapping/BoundResource.java) defines lookup, presence, and pointers.
`bindPatchWithSources` reuses the validated document. Binding diagnostics use resource-relative
locations. Successful source locations are document-relative.

Jackson follows the configured mapper's effective bean properties, `PatchPresence`,
`@JsonApiPatchPresence` wrappers and supported `Optional` wrappers. It tracks indices in stock, index-preserving arrays and lists (`ArrayList`,
`LinkedList`). Set elements, indices in merged or null-skipping containers, and descendants of maps,
opaque conversions, ambiguous nested names, or unproven polymorphic shapes remain unresolved.

Jackson can locate direct relationship identifiers and supported `RelationshipLinkage` occurrences,
including a wrapper's supplied and bound identifier `meta` object. Its children remain unresolved
because the wrapper converts the value again.

## Resolved resource mappings

Integrations can ask the configured Jackson 3 runtime about a DTO or resource without binding a
sample document. Use the resource element type for a collection.

```java
var runtime = JsonApiJackson3.jsonApi(mapper);
var patch = runtime.describe(ArticlePatch.class, ResourceDescription.Use.TYPED_PATCH);
```

Choose `CREATE_READ`, `TYPED_PATCH` or `RESOURCE_WRITE` for the operation. The immutable result
optionally describes the mapped identifier's logical name and Java type hint, plus attributes and
bare typed references. Write descriptions also cover direct to-one and to-many resource relationships.
The target class identifies the declared mapping without granting inclusion. PATCH distinguishes
omission from explicit null. Identifiers remain JSON strings regardless of their Java type. Property
codecs, validation constraints and field selection remain outside the description.

An unsupported mapping returns `Optional.empty()` instead of a partial description. Invalid
declarations encountered during resolution keep their mapping diagnostics.

## Advanced entry points

[`JsonApiJackson3`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) creates each
capability from a caller-configured `JsonMapper`:

| Capability | Public API |
|------------|------------|
| Validated document codec | [`JsonApiDocumentReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDocumentReader.java), [`JsonApiDocumentWriter`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDocumentWriter.java) |
| Domain mapping and flat binding | [`JsonApiResourceMapper`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiResourceMapper.java), [`JsonApiResourceBinder`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiResourceBinder.java) |
| Heterogeneous typed documents | [`JsonApiDomainDocumentReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDomainDocumentReader.java), [`JsonApiDomainDocument`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDomainDocument.java) |
| Presence-aware PATCH | [`JsonApiPatchCommandReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiPatchCommandReader.java), [`JsonApiPatchDtoReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiPatchDtoReader.java) |

Use them when Level 1 is not enough, for example a parameterized root `JavaType`, heterogeneous
typed envelopes over an explicit `ResourceTypeRegistry`, or direct codec and mapping composition.
Each type's Javadoc owns its contract.

Neutral contracts come from [`jsonapi-java-api`](../jsonapi-java-api/README.md). This adapter owns
mapping orchestration and configured Jackson 3 property and type discovery, naming, conversion,
construction, and native diagnostics in `internal.mapping`. The
[architecture overview](../docs/architecture.md) owns that split.

## Jackson 3 boundary

- Production integration uses `tools.jackson.*` and must not import `com.fasterxml.jackson.*` or
  `com.kazforge.jsonapi.core.internal`.
- Public advanced APIs follow Jackson 3's unchecked exception model; caller-owned streams, writers,
  parsers, and generators remain open.
- Factories never mutate the caller mapper. Capabilities derive isolated mappers only when native
  modules or introspection state require it.
- The public composition package may depend on mapping contracts and the two internal responsibilities;
  `internal.mapping` and `internal.codec` do not depend back on composition or on each other.
- Supported signatures do not expose this adapter's `internal` implementation packages, and this module does not redeclare
  neutral contract types.
- Jackson 3 property, serializer/deserializer, and PATCH-marker mechanics stay adapter-local. The
  `PatchPresence` module is registered only on derived typed-PATCH mappers, never the caller mapper.

## Test ownership

Behavioral characterization lives in the direct Spock specs under
[`src/test/groovy/com/kazforge/jsonapi/jackson3/contract`](src/test/groovy/com/kazforge/jsonapi/jackson3/contract).
Adjacent adapter specs cover configured Jackson mechanics, codec and schema checks, and advanced
entry points; `internal/mapping` and `internal/codec` specs exercise their respective responsibilities.
Each consuming spec owns setup and assertions.

### Test fixtures

This module's ordinary test source set owns passive application-shaped DTOs, the
[canonical JSON corpus](src/test/resources/jsonapi/corpus/1.1/README.md),
[pinned draft schemas](src/test/resources/jsonapi/schema/vendor/1.1-pr1603/README.md), and the
`TestFixtureResources` classpath loader. These are test-only inputs shared across this adapter's
suites, not a published test-fixtures variant.
The [fixture package documentation](src/test/java/com/kazforge/jsonapi/fixtures/package-info.java)
and [ADR-009](../docs/adr/009-architectural-tests.md) describe the passive-fixture boundary;
adapter-local architecture checks enforce it.

## Non-goals

This module does not provide HTTP or media-type policy, query parsing, field authorization,
persistence lookup or projection execution, graph hydration, PATCH authorization, or mutation of
application state. It does not detect another Jackson major at runtime.

See the [architecture overview](../docs/architecture.md),
[conformance checklist](../docs/conformance.md),
[ADR-004](../docs/adr/004-jackson-integration.md), and
[ADR-012](../docs/adr/012-level-one-application-api-contract.md).
