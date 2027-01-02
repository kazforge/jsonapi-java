# jsonapi-java-core

<!-- x-release-please-start-version -->
Immutable Java values and validation for [JSON:API v1.1](https://jsonapi.org/). For examples, see
[Relationships and documents](https://jsonapi.kazforge.com/core/1.3.1/relationships-and-documents/).
<!-- x-release-please-end -->

## Build and validate a document

1. Construct a [model](src/main/java/com/kazforge/jsonapi/core/model/package-info.java) document.
   Constructors check rules within each value and take immutable snapshots of input collections.
2. Pass the document and a
   [ValidationContext](src/main/java/com/kazforge/jsonapi/core/aggregate/ValidationContext.java)
   to [JsonApiDocumentValidator](src/main/java/com/kazforge/jsonapi/core/aggregate/JsonApiDocumentValidator.java).
   It checks whole-document rules such as resource identity and full linkage, plus rules for the
   selected operation and endpoint.
3. Handle failures using the rule code and member path on
   [JsonApiValidationException](src/main/java/com/kazforge/jsonapi/core/validation/JsonApiValidationException.java).

Use Java `null` on a nullable model component to omit a member. For example, a relationship with
links can omit `data`. Use `RelationshipData.NullLinkage` for `"data": null` (empty to-one) or
`RelationshipData.IdentifierCollectionLinkage.empty()` for `"data": []` (empty to-many).
See the [model package](src/main/java/com/kazforge/jsonapi/core/model/package-info.java) for
other wire states and the [conformance checklist](../docs/conformance.md) for supported rules.

## Module boundaries

Core has no functional third-party runtime dependencies. It preserves valid additional members
without interpreting extension semantics. Codecs, HTTP integration, query parsing and
persistence belong outside core. The
[internal package](src/main/java/com/kazforge/jsonapi/core/internal/package-info.java) contains
implementation helpers outside the supported API.

See the [architecture overview](../docs/architecture.md) for module and package dependencies.
