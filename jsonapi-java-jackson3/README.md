# jsonapi-java-jackson3

Native Jackson 3 implementation of the major-neutral Level-1 JSON:API contract, plus advanced
document codec, mapping, flat binding, typed-envelope, and PATCH capabilities.

<!-- x-release-please-start-version -->
User setup and examples belong to the [public guide](https://jsonapi.kazforge.com/core/1.3.1/getting-started/).
<!-- x-release-please-end -->

## Jackson support

The minimum supported and published dependency baseline is **Jackson 3.1.7** for
`jackson-databind`, on the sustainable **3.1 LTS line**. Consumer or framework dependency management
may select newer compatible Jackson 3 versions.

Renovate updates the separate current-test version in the [version catalog](../gradle/libs.versions.toml).
See [how to verify both versions](../docs/release.md#dependency-baseline-acceptance).

## Packages

| Package | Responsibility |
|---------|----------------|
| [`com.kazforge.jsonapi.jackson3`](src/main/java/com/kazforge/jsonapi/jackson3/package-info.java) | Public configured runtime, factory, codec, mapping/binding, typed-envelope, and PATCH entry points |
| [`com.kazforge.jsonapi.jackson3.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/package-info.java) | Public [`RelationshipLinkageMapper`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/RelationshipLinkageMapper.java) and [`ResourceDescription`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/ResourceDescription.java) contracts |
| [`com.kazforge.jsonapi.jackson3.internal.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/internal/mapping/package-info.java) | Mapping orchestration, binding, PATCH, and configured Jackson mechanics; unsupported API |
| [`com.kazforge.jsonapi.jackson3.internal.codec`](src/main/java/com/kazforge/jsonapi/jackson3/internal/codec/package-info.java) | Self-contained token codec and wire-helper implementation; unsupported API |

## Runtime entry point

[`JsonApiJackson3`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) creates the
configured [`Jackson3JsonApi`](src/main/java/com/kazforge/jsonapi/jackson3/Jackson3JsonApi.java)
runtime implementing neutral [`JsonApi`](../jsonapi-java-api/README.md). See the
[adapter package Javadoc](src/main/java/com/kazforge/jsonapi/jackson3/package-info.java) for
configuration, mapper ownership, and I/O behavior.

Create reads and typed PATCH can return
[`BoundResource`](../jsonapi-java-api/src/main/java/com/kazforge/jsonapi/mapping/BoundResource.java)
with exact, document-relative source pointers. Jackson only tracks indices in stock arrays and
lists when conversion preserves positions. It can locate a supplied and bound identifier `meta`
object in `RelationshipLinkage`, while its children remain unresolved because the wrapper converts
the value again. See [ADR-017](../docs/adr/017-successful-binding-source-attribution.md) for the
binding and source-capture design.

## Resolved resource mappings

Integrations can ask the configured Jackson 3 runtime about a DTO or resource without binding a
sample document. Use the resource element type for a collection.

```java
var runtime = JsonApiJackson3.jsonApi(mapper);
var patch = runtime.describe(ArticlePatch.class, ResourceDescription.Use.TYPED_PATCH);
```

Choose `CREATE_READ`, `TYPED_PATCH` or `RESOURCE_WRITE`. An unsupported mapping returns
`Optional.empty()`; invalid declarations keep their mapping diagnostics. See
[`ResourceDescription`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/ResourceDescription.java)
for what the result describes.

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

## Jackson 3 boundary

Production uses `tools.jackson.*` and stays out of Core internals. Typed PATCH registers its
presence-marker module only on a derived mapper. See the
[architecture boundaries](../docs/architecture.md#authority-boundaries) for the mapping and codec
split, and [conformance](../docs/conformance.md#delegated-and-transport-boundaries) for application
responsibilities.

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
