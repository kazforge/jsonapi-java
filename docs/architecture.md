# Architecture

## System boundary

An application calls the neutral `JsonApi` interface to read a resource. The Jackson 3 adapter
decodes the wire document, Core validates it, and the adapter binds the resource to a Java value.
On a write, the adapter maps application values back to a core document and validates it before
emitting JSON. The application owns the endpoint, authorization, query execution, and persistence.

## Primary flows

**Reading a document.** The Jackson token reader builds immutable core values. Their constructors
enforce local rules and preserve the difference between an absent member, explicit null, and an
empty collection. Resource identifiers retain their wire strings. Once the document is complete,
`JsonApiDocumentValidator` checks whole-document rules, including identity and full linkage, in the
context of the operation and endpoint role. Raw document reads return this validated `JsonApiDocument`.

For a resource read, the adapter checks the expected primary-data shape and binds the DTO using the
configured Jackson mapper. Flat binding reads relationships as linkage. Only the typed-envelope
reader binds `included` resources independently, using an explicit resource type registry.

For a resource update, the adapter projects the validated primary resource into a `PatchCommand` or
a typed DTO with `PatchPresence<T>` members. Both preserve omission and explicit null and ignore
`included`. Structured attributes can carry nested changes. A supplied array, collection, map, or
relationship linkage requests a whole-value replacement. The application authorizes and applies
those changes.
[PATCH guide](site/patches.md) · [ADR-010](adr/010-resource-patch-binding.md)

Create and typed PATCH binding can also return a `BoundResource<T>`. The adapter captures wire
presence during the same binding, without constructing the DTO twice. The snapshot retains no raw
values. It gives an exact document-relative pointer for a supplied value and distinguishes a known
omission from a path it cannot resolve. Binding an already validated PATCH document avoids a second
parse and validation. [ADR-017](adr/017-successful-binding-source-attribution.md)

**Writing a document.** The adapter maps application values to resources and their relationships
to linkage. For a compound document, it combines the operation’s requested includes and fieldsets
(`RepresentationSelection`) with the fields, paths, and traversal limits the application allows
(`RepresentationPolicy`). Link decoration can add links to the resources and relationships already
mapped. A `MappedDocument` carries any full-linkage exemptions caused by sparse fieldsets. The
writer combines those exemptions with its validation context, runs core validation, and only then
emits JSON tokens. [Query and representation guide](site/query-and-representation.md)

## Modules and dependency direction

| Module | Responsibility | Direct project dependencies |
| --- | --- | --- |
| [Core](../jsonapi-java-core/README.md) | Immutable wire model and local and whole-document validation | None |
| [Annotations](../jsonapi-java-annotations/README.md) | Resource types and property roles for mapping | None |
| [API](../jsonapi-java-api/README.md) | Backend-independent contracts for document operations, mapping, representation, diagnostics, and PATCH | Core |
| [Query](../jsonapi-java-query/README.md) | Parses includes, fieldsets, and sort. Preserves filter, page, and unknown parameters for the application. | API |
| [Jackson 3](../jsonapi-java-jackson3/README.md) | Implements the neutral API and provides the native codec, mapper, and binders | API, annotations, Core |

The [Gradle settings](../settings.gradle.kts) list the modules. The API has no Jackson imports.
The separate Spring companion consumes released public contracts and owns its framework
compatibility. [ADR-007](adr/007-module-boundaries.md)

## Authority boundaries

Annotations assign JSON:API roles. The caller’s configured Jackson mapper determines visible Java
properties, external names, creators, and conversions. When a capability needs its own modules or
introspection state, the adapter derives an isolated mapper and leaves the caller’s mapper untouched. [ADR-004](adr/004-jackson-integration.md)

Within the adapter, `internal.mapping` resolves mapping definitions and runs the read, write, and
PATCH steps. The [package map](../jsonapi-java-jackson3/src/main/java/com/kazforge/jsonapi/jackson3/internal/mapping/package-info.java)
identifies the implementation for each operation. Its sibling `internal.codec` reads and emits
tokens. Neither package depends on the other. [ADR-015](adr/015-responsibility-based-mapping-and-native-wire-codecs.md)
introduced this split. [ADR-016](adr/016-jackson-3-only-product-scope.md) superseded its
multi-backend scope. The 0.3.0 release retired the Jackson 2 adapter and the separate mapping
artifact. Historical 0.2.0 artifacts keep their original scope.

Mapped relationships carry `data`. Use the core document model for links-only or meta-only
relationships. Resource, relationship, and identifier metadata belong to distinct wire locations.
`RelationshipLinkage<T, M>` carries identifier metadata that changes with whole-linkage replacement.
[ADR-005](adr/005-domain-mapping-and-inclusion.md) · [ADR-011](adr/011-flat-whole-object-meta-mapping.md)

## Public API ownership

The supported surface under `com.kazforge.jsonapi` includes documented consumer types and extension
points. Packages named `internal` are unsupported, even when a class is public. The neutral
`JsonApi` groups resource, relationship, document, and PATCH operations. The adapter exposes direct
codec and mapping control, Jackson parameterized types, and heterogeneous typed envelopes.
[ADR-012](adr/012-level-one-application-api-contract.md)

Review changes for source and binary compatibility and for observable behavior, including changes
behind a supported API. Raising a supported minimum or dropping a supported line is a breaking
change requiring a maintainer decision. Published Jackson dependencies use ordinary version
declarations so consumers can select a newer compatible version. The [adapter README](../jsonapi-java-jackson3/README.md#jackson-support)
gives the supported baseline. The [release guide](release.md#dependency-baseline-acceptance)
explains how to verify it. [ADR-014](adr/014-unified-release-train.md)

## Diagnostics

| Failure | What the caller receives |
| --- | --- |
| Direct core construction, aggregate validation, or validation before a write | `JsonApiValidationException` with a rule code and pointer |
| Decoding or validation during a document read | `JsonApiDocumentReadException` with a category, document pointer, safe source location, and a rule code for validation failures |
| Mapping, binding, representation selection, or PATCH projection | `JsonApiMappingException` with a mapping diagnostic and an optional location |

Mapping pointers start relative to the resource. Document-level operations can place them under
`/data` or `/included`. When a failure has no meaningful coordinate, the location is absent.
The [diagnostics guide](site/diagnostics.md) covers error handling and query parser failures.

## Enforcement

ArchUnit specs check module and package dependencies, keep adapter internals out of public
signatures, and keep shared fixtures free of test orchestration. When a protected dependency rule
changes, update the enforcing spec and [ADR-009](adr/009-architectural-tests.md) together.
The [shared library convention](../build-logic/src/main/kotlin/jsonapi-java-library.gradle.kts)
defines the coverage and Javadoc checks. See the [contributor guide](../CONTRIBUTING.md#check-your-change)
for verification commands.

## Documentation ownership

Module READMEs list entry points, package documentation explains package responsibilities, and
Javadoc specifies public contracts. The [user guide](site/index.md) covers usage, the
[conformance checklist](conformance.md) tracks feature support, and the [ADRs](adr/README.md)
record decisions and their rationale. See the [documentation index](README.md) for other guides.
