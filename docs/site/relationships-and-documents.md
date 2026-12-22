---
title: "JSON:API relationships, linkage, and documents"
description: "Serve a standalone JSON:API relationship endpoint, preserve absent, null, and empty document states, and write error documents in Java."
---

# JSON:API relationships, linkage, and documents {#relationships-and-documents}

In [Resources](resources.md#write-relationships-read-linkage), `GET /articles/1` carried the
article's author linkage inside `data.relationships.author.data`. JSON:API also defines a
[standalone relationship endpoint](https://jsonapi.org/format/1.1/#fetching-relationships) that
serves the linkage itself, plus [document states](https://jsonapi.org/format/1.1/#document-top-level)
and [error documents](https://jsonapi.org/format/1.1/#error-objects) that a flat DTO cannot
express. This guide continues the article example through all three.

Reuse the configured `JsonApi api` from [runtime setup](getting-started.md#configure-a-runtime).
JSON input names such as `responseBody` refer to Java strings containing the shown document, and
output JSON is indented for readability.

## Serve a relationship endpoint {#relationship-linkage-documents}

On a relationship endpoint such as `GET /articles/1/relationships/author`, primary `data` is the
[linkage](https://jsonapi.org/format/1.1/#document-resource-object-linkage) itself: a
[resource identifier](https://jsonapi.org/format/1.1/#document-resource-identifier-objects),
`null`, or an identifier array. `api.relationships()` reads and writes these documents without a
DTO class or `ResourceTypeRegistry`. It moves identifiers only, never related-resource lookup or
persistence.

Ada, `people` / `p1`, is the author of article `1`. Serve her linkage:

```java
import com.kazforge.jsonapi.core.model.ResourceIdentifier;

ResourceIdentifier ada = ResourceIdentifier.of("people", "p1");
String authorJson = api.relationships().writeToOne(ada);
```

`authorJson` contains this linkage document:

```json
{
  "data": {
    "type": "people",
    "id": "p1"
  }
}
```

A client reads the same response without registering a `Person` DTO:

```java
ResourceIdentifier author = api.relationships().readToOne(authorJson);
```

`author.type()` is `"people"` and `author.id()` is the wire string `"p1"`, even when the `Person`
DTO declares a native Java ID. To bind the relationship property to an application reference type
instead, [configure a relationship linkage mapper](configuration.md#custom-relationship-linkage-targets).
To change this linkage inside a resource `PATCH /articles/1` payload, see
[Relationships replace linkage](patches.md#relationships-replace-linkage).

### To-many linkage

A to-many endpoint, such as an article's co-authors, writes the identifiers as a collection:

```java
import java.util.List;

List<ResourceIdentifier> coauthors = List.of(
    ada,
    ResourceIdentifier.of("people", "p2")
);
String coauthorsJson = api.relationships().writeToMany(coauthors);
```

`coauthorsJson` contains:

```json
{
  "data": [
    {
      "type": "people",
      "id": "p1"
    },
    {
      "type": "people",
      "id": "p2"
    }
  ]
}
```

Read a to-many linkage document with `readToMany`:

```java
List<ResourceIdentifier> linkedCoauthors = api.relationships().readToMany(coauthorsJson);
```

`linkedCoauthors` contains the `people` / `p1` and `people` / `p2` identifiers in order.

### Null, empty, and absent states {#null-to-one-linkage}

JSON:API distinguishes three wire states that a flat DTO collapses into Java `null` or an empty
collection. The document model preserves these distinctions, while typed resource reads require
the appropriate document shape:

| State | Primary `data` | `api.relationships()` | Core model |
|-------|----------------|------------------------|------------|
| Absent | member omitted | always writes `data` | Java `null`; `hasDataMember()` is `false` |
| Explicit `null` | `"data": null` | `readToOne` returns Java `null` | `DocumentData.NullData`; `RelationshipData.NullLinkage` |
| Empty collection | `"data": []` | `readToMany` returns an empty list | empty `ResourceCollection`, `IdentifierCollection`, or `IdentifierCollectionLinkage` |

On a to-one endpoint, an article with no author carries explicit `null`:

```java
String noAuthorJson = api.relationships().writeToOne(null);
ResourceIdentifier clearedAuthor = api.relationships().readToOne(noAuthorJson);
```

`noAuthorJson` is `{"data": null}` and `clearedAuthor` is Java `null`. An empty to-many
relationship is an empty array, a distinct state from `null`:

```java
String noCoauthorsJson = api.relationships().writeToMany(List.of());
List<ResourceIdentifier> noCoauthors = api.relationships().readToMany(noCoauthorsJson);
```

`noCoauthorsJson` is `{"data": []}` and `noCoauthors` is an empty list (`List.of()`), never `null`.

`readToOne` and `readToMany` enforce cardinality rather than converting across shapes: `readToOne`
rejects `"data": []`, and `readToMany` rejects `"data": null` or a single identifier object. Both
reject `attributes`, `relationships`, and `links` on a primary identifier; [Diagnostics](diagnostics.md)
reports the exact code and location. To read linkage documents with top-level `links` or `meta`,
use [the document model](#preserve-document-state).

### Typed linkage within resource DTOs {#typed-linkage}

[Typed resource references](resources.md#typed-resource-references) support persistent IDs only.
Binding rejects linkage with a `lid`, even when `id` is also present, and writing a materialized
reference whose resource carries a `lid` is rejected too. A plain typed reference also rejects
supplied identifier meta. Declare `RelationshipLinkage<ResourceReference<Person, UUID>, AuthorMeta>`
to keep per-identifier metadata, or the same wrapper per element of a to-many relationship;
relationship-level `@JsonApiRelationshipMeta` is independent. Use raw `ResourceIdentifier`, as on
the endpoints above, for linkage that needs to retain a local ID alongside `id`, or untyped
identifier meta. The standalone endpoints require `id`: a `lid`-only identifier fails with
`RESOURCE_ID_REQUIRED`. The only `lid`-only linkage that validates is a
[create request](resources.md#optional-local-identifiers) relationship referring back to the
primary resource by `lid`.

## Preserve document state {#preserve-document-state}

`api.resources()` reads bind a resource object or array to a flat Java DTO, which cannot represent
every valid document: a response whose primary `data` is `null`, a metadata-only document that
omits `data`, or [links-only relationships](#links-only-and-meta-only-relationships). When you need
those exact states, read and write the immutable core `JsonApiDocument` with `api.documents()`.

An ordinary single-resource response does not need the raw document merely to emit explicit-null
primary `data`: [`writeNullableOne`](resources.md#write-an-absent-resource) keeps that response in
the typed resource pipeline. Relationship-linkage documents stay on `api.relationships()`.

Suppose `GET /articles/1/author` returns `responseBody` because no author is assigned:

```json
{
  "data": null
}
```

Read it with `DocumentReadContext.resourceDefaults()`:

```java
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.document.DocumentReadContext;

DocumentReadContext resourceContext = DocumentReadContext.resourceDefaults();
JsonApiDocument document = api.documents().read(responseBody, resourceContext);
DocumentData primaryData = document.data();
```

`document.hasDataMember()` is `true`, and `primaryData` is `DocumentData.NullData.INSTANCE`, not
Java `null`. Writing `document` back preserves the explicit-null `data` member:

```java
String responseJson = api.documents().write(document);
```

`responseJson` has the same `{"data": null}` shape as `responseBody`. By contrast,
`{"meta": {"total": 0}}` reads with `hasDataMember()` `false`, `data()` Java `null`, and `meta()`
containing `"total": 0` — the absent state from
[Null, empty, and absent states](#null-to-one-linkage).

`api.documents().read(...)` requires an explicit `DocumentReadContext` because a JSON object with
only `"type"` and `"id"` — or an empty array — is valid both as a resource with no attributes and
as a resource identifier. For a relationship-endpoint response (`linkageBody`) that also carries
top-level `links`:

```json
{
  "data": {
    "type": "people",
    "id": "p1"
  },
  "links": {
    "self": "/articles/1/relationships/author",
    "related": "/articles/1/author"
  }
}
```

select identifier decoding and relationship-endpoint validation together:

```java
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.validation.PrimaryDataContext;
import com.kazforge.jsonapi.document.PrimaryDataKind;

ValidationContext relationshipValidation = ValidationContext.defaults()
    .withPrimaryDataContext(PrimaryDataContext.RELATIONSHIP);
DocumentReadContext linkageContext = DocumentReadContext.of(
    relationshipValidation,
    PrimaryDataKind.RESOURCE_IDENTIFIER
);

JsonApiDocument linkage = api.documents().read(linkageBody, linkageContext);
```

`linkage.data()` is a `DocumentData.SingleIdentifier` for `people` / `p1`, and `linkage.links()`
preserves the `self` and `related` links. `DocumentReadContext.identifierDefaults()` selects
identifier decoding while keeping resource-endpoint validation rules; select
`PrimaryDataContext.RELATIONSHIP` explicitly, as above, for relationship endpoints.
`api.documents().write(...)` uses resource-endpoint validation for responses. It supports top-level
`meta` and `links.self` but rejects `links.related` with `INVALID_LINKS_CONTEXT`
at `/links/related`. Use [resource operations](resources.md) to author create or update documents.

## Links-only and meta-only relationships

DTO-mapped relationships always carry `data` (even when `null` or `[]`). For a response that
intentionally omits relationship `data` and exposes only navigation links or relationship metadata,
construct the relationship in the core model:

```java
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.core.model.Link;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.core.model.Relationship;
import com.kazforge.jsonapi.core.model.Relationships;
import com.kazforge.jsonapi.core.model.ResourceObject;
import java.util.Map;

Link authorUrl = new Link.StringLink("/articles/1/author");
Links authorLinks = Links.ofLinks(Map.of("related", authorUrl));
Relationship authorLink = Relationship.linkOnly(authorLinks);
Relationships relationships = Relationships.ofRelationships(
    Map.of("author", authorLink)
);

ResourceObject articleResource = ResourceObject.of("articles", "1")
    .withRelationships(relationships);
DocumentData articleData = new DocumentData.SingleResource(articleResource);
JsonApiDocument authorDocument = JsonApiDocument.withData(articleData);

String linksOnlyJson = api.documents().write(authorDocument);
```

`linksOnlyJson` contains the article with a links-only `author` relationship:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "relationships": {
      "author": {
        "links": {
          "related": "/articles/1/author"
        }
      }
    }
  }
}
```

Here, `authorLink.hasDataMember()` is `false` and `authorLink.data()` is `null` — the absent state.

For relationship metadata without linkage or links, use `Relationship.metaOnly(...)` instead:

```java
Meta visibility = Meta.of(Map.of("visible", false));
Relationship authorMeta = Relationship.metaOnly(visibility);
ResourceObject metaArticle = ResourceObject.of("articles", "1")
    .withRelationships(Relationships.ofRelationships(Map.of("author", authorMeta)));

String metaOnlyJson = api.documents().write(
    JsonApiDocument.withData(new DocumentData.SingleResource(metaArticle))
);
```

`metaOnlyJson` contains:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "relationships": {
      "author": {
        "meta": {
          "visible": false
        }
      }
    }
  }
}
```

Core constructors check local invariants — a links-only relationship requires a non-pagination
link such as `self` or `related` — and `api.documents().write(...)` validates whole-document rules
before serializing. With only `jsonapi-java-core` and no adapter, run aggregate validation
explicitly on the same model:

```java
import com.kazforge.jsonapi.core.aggregate.JsonApiDocumentValidator;

JsonApiDocumentValidator validator = new JsonApiDocumentValidator();
ValidationContext validation = ValidationContext.defaults();

validator.validate(authorDocument, validation);
```

Neither core construction nor document validation executes application business logic, resolves
URIs, or checks persisted state.

Links-only and meta-only relationships are valid response and general document forms, **not** valid
replacements for supplied relationships on the primary resource in create (`readCreate`) or update
(`readPatch`) requests. A supplied relationship on the primary resource must include `data`;
otherwise validation fails with `RELATIONSHIP_DATA_REQUIRED`. Relationships on
[included resources](https://jsonapi.org/format/1.1/#document-compound-documents) are exempt.
Additive [resource link decorators](configuration.md#resource-link-decorators)
can add `links` to an existing mapped relationship, but they cannot create a data-less relationship
or remove linkage.

## Error documents

An [error document](https://jsonapi.org/format/1.1/#error-objects) carries top-level `errors`
instead of `data`. Core construction and validation enforce JSON:API error-document structure:
`errors` and `data` cannot coexist, each `ErrorObject` requires at least one standard member, and
`source.pointer` must be valid RFC 6901 syntax. Your application chooses the HTTP status, error
code, safe message, and response policy.

Suppose a client supplies `"title": ""` in `/data/attributes/title` and your application requires
a non-empty title. Because `/data/attributes/title` identifies an existing value in the request, it
is a valid JSON:API `source.pointer`:

```java
import com.kazforge.jsonapi.core.model.ErrorObject;
import com.kazforge.jsonapi.core.model.ErrorSource;
import com.kazforge.jsonapi.core.model.JsonApiDocument;

ErrorSource source = ErrorSource.builder()
    .pointer("/data/attributes/title")
    .build();

ErrorObject error = ErrorObject.builder()
    .status("422")
    .code("title-required")
    .title("Title is required")
    .source(source)
    .build();
JsonApiDocument errorDocument = JsonApiDocument.withError(error);

String errorJson = api.documents().write(errorDocument);
```

`errorJson` contains:

```json
{
  "errors": [
    {
      "status": "422",
      "code": "title-required",
      "title": "Title is required",
      "source": {
        "pointer": "/data/attributes/title"
      }
    }
  ]
}
```

Read error documents through `api.documents()`:

```java
import com.kazforge.jsonapi.document.DocumentReadContext;
import java.util.List;

DocumentReadContext responseContext = DocumentReadContext.resourceDefaults();
JsonApiDocument readErrors = api.documents().read(errorJson, responseContext);
List<ErrorObject> reportedErrors = readErrors.errors();
```

`reportedErrors` contains the `title-required` error, and `readErrors.hasDataMember()` is `false`.

`ErrorSource` checks RFC 6901 pointer syntax only; the library does not verify that the pointer
resolves against the request payload or convert library exceptions into HTTP error responses
automatically. For the four exception families, stable codes, and application-owned error
attribution, see [Diagnostics](diagnostics.md). A diagnostic path is not automatically a valid
request `source.pointer`; the HTTP status and public detail stay with your application.

## Choose an application or Jackson-specific API {#ordinary-or-advanced}

Use `JsonApi` for the operations shown in this guide. The Jackson 3 adapter also exposes
Jackson-specific readers, writers, mappers, and binders for direct control over types, validation,
and mapping policy — for example, parameterized `JavaType` targets, custom codec validation, or
primary and included DTOs of different resource types with an explicit `ResourceTypeRegistry`.
Typed document readers bind included resources independently, not into DTO relationships. Jackson 3
APIs follow Jackson 3's unchecked exception model; `JsonApi` stream operations wrap `IOException`
in `UncheckedIOException`. Sources and sinks you supply stay open.

<!-- x-release-please-start-version -->
The Jackson-specific factories are on
[`JsonApiJackson3`](https://www.javadocs.dev/com.kazforge/jsonapi-java-jackson3/1.2.0/com/kazforge/jsonapi/jackson3/JsonApiJackson3.html).
<!-- x-release-please-end -->
