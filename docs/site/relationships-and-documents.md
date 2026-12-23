---
title: "JSON:API relationships, linkage, and documents"
description: "Serve a standalone JSON:API relationship endpoint, preserve absent, null, and empty document states, and write error documents in Java."
---

# JSON:API relationships, linkage, and documents {#relationships-and-documents}

In [Resources](resources.md#write-relationships-read-linkage), the article identified Ada as
its author. Which URL should a client use to find out more about her?

| Request | What the client gets in `data` |
| --- | --- |
| `GET /articles/1` | The article, with Ada's identifier in `relationships.author.data` |
| `GET /articles/1/relationships/author` | Ada's identifier, `{"type":"people","id":"p1"}` |
| `GET /articles/1/author` | Ada's resource, including attributes such as her name |

The examples reuse [`api` from Getting started](getting-started.md#configure-a-runtime).

## Serve a relationship endpoint {#relationship-linkage-documents}

A [relationship endpoint](https://jsonapi.org/format/1.1/#fetching-relationships) returns
[linkage](https://jsonapi.org/format/1.1/#document-resource-object-linkage). For one author,
that's a [resource identifier](https://jsonapi.org/format/1.1/#document-resource-identifier-objects)
or `null`. For several authors, it's an array of identifiers.

To respond to `GET /articles/1/relationships/author`, you only need Ada's resource type
and ID. Pass her identifier to `writeToOne`:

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

On the client, read the identifier directly. You can skip the `Person` DTO and `ResourceTypeRegistry`:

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

An article with no author and an article with no co-authors produce different responses.
A [document](https://jsonapi.org/format/1.1/#document-top-level) containing only metadata
can omit `data` altogether. Here's how to tell the three cases apart:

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

`readToOne` rejects an array, even an empty one. `readToMany` rejects `null` and single
identifiers. Both reject `attributes`, `relationships` and `links` on a primary identifier.
See [Diagnostics](diagnostics.md) to find the error code and location. To read linkage documents with top-level `links` or `meta`,
use [the document model](#preserve-document-state).

### Typed linkage within resource DTOs {#typed-linkage}

When you read an article, choose the Java type of `author` based on what you need to keep.

| What you need | Type for the relationship |
| --- | --- |
| A persistent ID with the Java type of `Person.id()` | [`ResourceReference<Person, UUID>`](resources.md#typed-resource-references) if `Person` uses UUIDs |
| That ID and metadata about the identifier | `RelationshipLinkage<ResourceReference<Person, UUID>, AuthorMeta>` |
| The original strings, a local ID alongside `id` or untyped identifier metadata | `ResourceIdentifier` |

For a to-many relationship with typed identifier metadata, wrap each identifier separately. Use `@JsonApiRelationshipMeta`
for metadata about the relationship as a whole.

A plain typed reference rejects identifier `meta`. Typed references also reject `lid` on input
or on a resource you supply for writing, even when it also has an `id`.

Standalone relationship endpoints require `id`. Sending only `lid` fails with
`RESOURCE_ID_REQUIRED`. The one place you can use `lid` alone for linkage is a
[create request](resources.md#optional-local-identifiers) where a relationship points back
to the new primary resource.

## Preserve document state {#preserve-document-state}

Suppose an editor removes Ada as the author. A client reading `GET /articles/1/author`
needs to distinguish an explicit `null` from a document that omits `data`. Use
`api.documents()` to keep that distinction in a `JsonApiDocument`. It also preserves
[relationships with links but no data](#links-only-and-meta-only-relationships).

If you only need to send a nullable resource, [`writeNullableOne`](resources.md#write-an-absent-resource)
handles that directly. For identifiers alone, use `api.relationships()`.

After the editor removes the author, `GET /articles/1/author` returns `{"data": null}`.
Read this response with `DocumentReadContext.resourceDefaults()`:

```java
import com.kazforge.jsonapi.core.model.DocumentData;
import com.kazforge.jsonapi.core.model.JsonApiDocument;
import com.kazforge.jsonapi.document.DocumentReadContext;

String responseBody = "{\"data\": null}";
DocumentReadContext resourceContext = DocumentReadContext.resourceDefaults();
JsonApiDocument document = api.documents().read(responseBody, resourceContext);
DocumentData primaryData = document.data();
```

`document.hasDataMember()` is `true`, and `primaryData` is `DocumentData.NullData.INSTANCE`, not
Java `null`. Writing `document` back preserves the explicit-null `data` member:

```java
String responseJson = api.documents().write(document);
```

`responseJson` still contains `{"data": null}`. Try reading `{"meta": {"total": 0}}` instead.
This time [`data` is absent](#null-to-one-linkage). `hasDataMember()` returns `false`,
`data()` returns Java `null` and `meta()` holds the total.

If your HTTP client gives you an `InputStream`, you can read the response directly
with `api.documents().read(in, resourceContext)`. To write the document to an
`OutputStream`, use `api.documents().write(document, out)`. The Jackson 3 adapter
leaves both streams open and throws `UncheckedIOException` if either stream fails.

### Read and write a relationship with top-level links

An object with only `type` and `id` could be a resource or an identifier. An empty array
is ambiguous for the same reason. `DocumentReadContext` tells the reader how to interpret
`data` and which endpoint rules to check.

Before the editor removed Ada, `GET /articles/1/relationships/author` could have returned
this document:

```json title="Response · linkageBody"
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

Pass the response body as a string (`linkageBody`) and select both identifier decoding
and relationship endpoint validation:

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

`linkage.data()` is a `DocumentData.SingleIdentifier` for Ada. `linkage.links()` keeps both
`self` and `related`. Set `PrimaryDataContext.RELATIONSHIP` explicitly here because
`DocumentReadContext.identifierDefaults()` still checks resource endpoint rules.

Write the document back with the same relationship validation context:

```java
String written = api.documents().write(linkage, relationshipValidation);
```

To write it to an `OutputStream` instead, pass the context before the stream:

```java
api.documents().write(linkage, relationshipValidation, out);
```

Without a validation context, `write` assumes a resource endpoint. It accepts `links.self`
and `meta`, but rejects `links.related` with `INVALID_LINKS_CONTEXT` at `/links/related`.
For create and update requests, use [resource operations](resources.md).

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

The constructor checks the relationship itself. For example, a links-only relationship
needs a link such as `self` or `related` in addition to any pagination links.
`api.documents().write(...)` checks the whole document. If you use `jsonapi-java-core`
on its own, run that check explicitly:

```java
import com.kazforge.jsonapi.core.aggregate.JsonApiDocumentValidator;

JsonApiDocumentValidator validator = new JsonApiDocumentValidator();
ValidationContext validation = ValidationContext.defaults();

validator.validate(authorDocument, validation);
```

Use links-only and meta-only relationships in responses or general documents. In a create
or update request, each relationship supplied on the primary resource needs `data`.
Otherwise `readCreate` or `readPatch` reports `RELATIONSHIP_DATA_REQUIRED`. This rule
exempts relationships on [included resources](https://jsonapi.org/format/1.1/#document-compound-documents).

To add a link while keeping an existing relationship's data, use a
[link decorator](configuration.md#resource-link-decorators). To omit the data or create a
new relationship, build it as shown above.

## Error documents

A client sends `"title": ""`. Your application requires a title, so it returns a
[JSON:API error](https://jsonapi.org/format/1.1/#error-objects) with status `422`.
The empty string is present in the request, so `source.pointer` can point to it:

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

An error document has `errors` instead of `data`. Each `ErrorObject` needs at least one standard
member. `ErrorSource` checks the pointer's RFC 6901 syntax. Check that the pointer actually
resolves in the request before returning it. [Diagnostics](diagnostics.md) shows how to choose
a status, public message and source when a library call fails.

## Which API should I use? {#ordinary-or-advanced}

| Task | Start with |
| --- | --- |
| Map DTOs, read relationship identifiers or bind a PATCH request | `JsonApi` with `resources()`, `relationships()` or `patches()` |
| Preserve absent, null and empty values, or work with errors and links-only relationships | `api.documents()` and the core model |
| Use a parameterized `JavaType`, custom codec validation or per-call mapping rules | Jackson 3 readers, writers, mappers and binders |
| Bind primary and included resources to different DTO classes | Jackson 3 typed document reader with a `ResourceTypeRegistry` |

The typed document reader binds included resources separately from DTO relationships.

<!-- x-release-please-start-version -->
The Jackson-specific factories are on
[`JsonApiJackson3`](https://www.javadocs.dev/com.kazforge/jsonapi-java-jackson3/1.2.0/com/kazforge/jsonapi/jackson3/JsonApiJackson3.html).
<!-- x-release-please-end -->
