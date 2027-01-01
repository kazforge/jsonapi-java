# jsonapi-java-jackson3

This adapter implements the Level-1 `JsonApi` interface using Jackson 3. It also exposes lower-level
APIs for reading and writing documents, mapping resources, and binding DTOs and PATCH requests.

<!-- x-release-please-start-version -->
See the [public guide](https://jsonapi.kazforge.com/core/1.3.1/getting-started/) for setup and examples.
<!-- x-release-please-end -->

## Jackson support

The adapter declares **`jackson-databind` 3.1.7** (Jackson 3.1 LTS) as its minimum dependency.
Applications and frameworks can select a newer compatible Jackson 3 version.

Renovate also updates a separate Jackson version for testing in the
[version catalog](../gradle/libs.versions.toml). See the
[release guide](../docs/release.md#dependency-baseline-acceptance) for how to test both versions.

## Packages

| Package | Responsibility |
|---------|----------------|
| [`com.kazforge.jsonapi.jackson3`](src/main/java/com/kazforge/jsonapi/jackson3/package-info.java) | Public runtime, factories, and lower-level APIs |
| [`com.kazforge.jsonapi.jackson3.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/package-info.java) | Public [`RelationshipLinkageMapper`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/RelationshipLinkageMapper.java) and [`ResourceDescription`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/ResourceDescription.java) contracts |
| [`com.kazforge.jsonapi.jackson3.internal.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/internal/mapping/package-info.java) | Internal resource mapping and DTO binding, including PATCH |
| [`com.kazforge.jsonapi.jackson3.internal.codec`](src/main/java/com/kazforge/jsonapi/jackson3/internal/codec/package-info.java) | Internal JSON token reader, writer, and helpers |

## Runtime entry point

Use [`JsonApiJackson3`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) to create a
[`Jackson3JsonApi`](src/main/java/com/kazforge/jsonapi/jackson3/Jackson3JsonApi.java) from your
configured `JsonMapper`. The runtime implements the backend-independent
[`JsonApi`](../jsonapi-java-api/README.md) interface. See the
[runtime Javadoc](src/main/java/com/kazforge/jsonapi/jackson3/Jackson3JsonApi.java) for shared settings
and the [package Javadoc](src/main/java/com/kazforge/jsonapi/jackson3/package-info.java) for stream
ownership.

When binding a create or typed PATCH request, ask for a
[`BoundResource`](../jsonapi-java-api/src/main/java/com/kazforge/jsonapi/mapping/BoundResource.java)
to look up where values came from in the request document. The adapter can report array and list
indices when built-in Jackson conversion preserves element positions. For identifier `meta` bound
through `RelationshipLinkage`, it can point to the meta object. A second conversion may change how
its members map to the input, so it leaves their pointers unresolved. See
[ADR-017](../docs/adr/017-successful-binding-source-attribution.md) for the design.

## Resolved resource mappings

Use `describe` to inspect how the runtime maps a DTO or resource type without binding a sample
document. For collections, pass the element type.

```java
var runtime = JsonApiJackson3.jsonApi(mapper);
var patch = runtime.describe(ArticlePatch.class, ResourceDescription.Use.TYPED_PATCH);
```

Choose `CREATE_READ`, `TYPED_PATCH`, or `RESOURCE_WRITE`. If the runtime cannot describe the whole
mapping, `describe` returns `Optional.empty()`. Invalid declarations still raise mapping errors.
See [`ResourceDescription`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/ResourceDescription.java)
for the fields in the result.

## Advanced entry points

[`JsonApiJackson3`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) creates each
capability from a caller-configured `JsonMapper`:

| Capability | Public API |
|------------|------------|
| Validated document codec | [`JsonApiDocumentReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDocumentReader.java), [`JsonApiDocumentWriter`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDocumentWriter.java) |
| Domain mapping and flat binding | [`JsonApiResourceMapper`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiResourceMapper.java), [`JsonApiResourceBinder`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiResourceBinder.java) |
| Heterogeneous typed documents | [`JsonApiDomainDocumentReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDomainDocumentReader.java), [`JsonApiDomainDocument`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiDomainDocument.java) |
| Presence-aware PATCH | [`JsonApiPatchCommandReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiPatchCommandReader.java), [`JsonApiPatchDtoReader`](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiPatchDtoReader.java) |

Use these APIs to pass a parameterized root `JavaType`, read a document with multiple resource
types through a `ResourceTypeRegistry`, or call the codec and mapper separately. See the linked
Javadoc for each API's contract.

## Jackson 3 boundary

The adapter uses `tools.jackson.*` and depends only on Core's public types. The
[factory Javadoc](src/main/java/com/kazforge/jsonapi/jackson3/JsonApiJackson3.java) explains mapper
ownership. See the [architecture boundaries](../docs/architecture.md#authority-boundaries) for the
mapping and codec split and [conformance](../docs/conformance.md#delegated-and-transport-boundaries)
for application responsibilities.

## Test ownership

The Spock specs under
[`src/test/groovy/com/kazforge/jsonapi/jackson3/contract`](src/test/groovy/com/kazforge/jsonapi/jackson3/contract)
cover the public contract. Other adapter specs cover Jackson configuration, codec and schema checks,
and advanced entry points. Specs under `internal/mapping` and `internal/codec` cover those packages.

### Test fixtures

The test source set contains DTOs, the
[canonical JSON corpus](src/test/resources/jsonapi/corpus/1.1/README.md),
[pinned draft schemas](src/test/resources/jsonapi/schema/vendor/1.1-pr1603/README.md), and the
`TestFixtureResources` classpath loader. The adapter shares these fixtures across its tests and
does not publish them.
The [fixture package documentation](src/test/java/com/kazforge/jsonapi/fixtures/package-info.java)
and [ADR-009](../docs/adr/009-architectural-tests.md) explain why fixtures contain data and leave
setup and assertions to the specs. The adapter's architecture tests enforce that split.
