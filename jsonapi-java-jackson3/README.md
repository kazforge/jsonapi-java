# jsonapi-java-jackson3

Native Jackson 3 implementation of the major-neutral Level-1 JSON:API contract, plus advanced
document codec, mapping, flat binding, typed-envelope, and PATCH capabilities.

<!-- x-release-please-start-version -->
User setup and examples belong to the [public guide](https://jsonapi.kazforge.com/core/0.10.0/getting-started/).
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
| [`com.kazforge.jsonapi.jackson3.mapping`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/package-info.java) | Public [`RelationshipLinkageMapper`](src/main/java/com/kazforge/jsonapi/jackson3/mapping/RelationshipLinkageMapper.java) contract |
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

The resource-create and typed-PATCH facets implement the neutral opt-in `WithSources` operations.
They capture immutable source metadata from the same configured binding, without a second conversion.
The validated-document PATCH path does not parse or validate again. Binding failures retain their
existing resource-relative diagnostics; successful source locations are document-relative.

Source lookup follows effective bean properties, transparent `PatchPresence`/`Optional` wrappers,
and stock index-preserving arrays and `List` implementations (`ArrayList`/`LinkedList`). It supports
direct relationship identifiers and proven `RelationshipLinkage` occurrence/meta locations, not included
resource hydration. A wrapper's identifier-meta object is attributed, but its descendants are
unresolved because the bound meta value converts again inside the DTO. Descendants of maps,
opaque/custom conversion, ambiguous nested spellings,
null/omitted parents, and unproven polymorphic shapes are unresolved. Sets and merged/null-skipping
containers do not establish positional correspondence. A caller may query an exact ancestor explicitly;
the runtime never silently substitutes one. The neutral type Javadocs own the path/presence contract.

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
