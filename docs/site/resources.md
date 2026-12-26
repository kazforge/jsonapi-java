---
title: "Read and write JSON:API resources as Java DTOs"
description: "Map JSON:API create requests and responses to Java DTOs. Add relationship linkage, resource collections, and document-level metadata."
---

# Read and write JSON:API resources as Java DTOs {#resources}

## Create an article {#read-an-incoming-create-request}

Use `readCreate` for a [create request](https://jsonapi.org/format/1.1/#crud-creating)
without an [`id`](https://jsonapi.org/format/1.1/#document-resource-object-identification).
Reuse the [`Article` record and `api` runtime from Getting started](getting-started.md#read-and-write-an-article).
Pass the entire `POST /articles` request body as the string `createBody`.

```java
Article requested = api.resources().readCreate(createBody, Article.class);

String assignedId = "1";
Article created = new Article(assignedId, requested.title());

String responseJson = api.resources().writeOne(created);
```

`readCreate` validates the document and maps its single
[resource object](https://jsonapi.org/format/1.1/#document-resource-objects) to an `Article`.
The request below omits `id`, so `requested.id()` is `null`. The title is `"Working with JSON:API"`.

The example uses `"1"` as the ID assigned when saving the article. Pass the saved article to
`writeOne` and return `responseJson` with
[`201 Created`](https://jsonapi.org/format/1.1/#crud-creating-responses-201).

### Request and response {#write-and-read-the-created-resource}

<div class="grid" markdown>

```json title="Request · createBody"
{
  "data": {
    "type": "articles",
    "attributes": {
      "title":
        "Working with JSON:API"
    }
  }
}
```

```json title="Response · responseJson"
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title":
        "Working with JSON:API"
    }
  }
}
```

</div>

Both `writeOne` and `readOne` require an `id`.
`api.resources().readOne(responseJson, Article.class)` returns the article with ID `"1"`.
Passing `createBody` to `readOne` [fails at `/data/id`](diagnostics.md#what-failed).

### Build a create request on the client {#author-a-create-document}

To send the request above from a Java client, pass a draft to `writeCreateDocument`:

```java
Article draft = new Article(null, "Working with JSON:API");
String createJson = api.resources().writeCreateDocument(draft);
```

Send `createJson` as the body of `POST /articles`. The server will assign the ID in this example.

## Locate values in a create request {#create-source-attribution}

To point a [validation error](relationships-and-documents.md#error-documents) at the title in
the request, use `readCreateWithSources`. The result lets you look up a JSON pointer by
Java property name:

```java
import com.kazforge.jsonapi.mapping.BindingSource;
import com.kazforge.jsonapi.mapping.BoundResource;
import java.util.List;

BoundResource<Article> bound = api.resources().readCreateWithSources(createBody, Article.class);
Article sourcedArticle = bound.resource();
BindingSource titleSource = bound.source(List.of("title"));
BindingSource idSource = bound.source(List.of("id"));
```

For `createBody`, `titleSource.presence()` is `PRESENT_VALUE` and
`titleSource.location().pointer()` is `/data/attributes/title`. Pointers use the JSON names,
including any Jackson renames. Since the request omits `id`, `idSource.presence()` is
`OMITTED` and `idSource.location()` is `null`.

## Choose how to handle identifiers {#create-id-and-lid}

### Reject client-generated IDs {#reject-client-generated-ids}

`readCreate` and `readCreateWithSources` accept
[client-generated IDs](https://jsonapi.org/format/1.1/#crud-creating-client-ids) by default.
If only the server assigns IDs, pass `CreateIdPolicy.REJECT` to `readCreateWithSources`:

```java
import com.kazforge.jsonapi.api.CreateIdPolicy;

Article articleWithoutId = api.resources()
    .readCreateWithSources(createBody, Article.class, CreateIdPolicy.REJECT)
    .resource();
```

The [request above](#write-and-read-the-created-resource) succeeds because it omits `data.id`.
Supplying `"id": "1"` on the article [fails the read](diagnostics.md#mapping-a-resource)
after document and resource type validation, before binding. A valid `lid` and IDs on
related resources are still allowed.

### Use a UUID in the DTO

Declare `@JsonApiId UUID id` with `java.util.UUID` if your application uses UUIDs.
`writeOne` writes `data.id` as a JSON string such as `"a34fb602-42da-4c16-bc3e-4fb9c8fbd410"`.
`readOne` and `readCreate` convert that string back to a `UUID`. An omitted ID in a create
request still gives you `null`. For other formats, see
[identifier conversion](configuration.md#identifier-conversion).

### Optional local identifiers

To refer to a new article within the same document, add a
[local identifier (`lid`)](https://jsonapi.org/format/1.1/#document-resource-object-identification):

```java
import com.kazforge.jsonapi.annotation.JsonApiLocalId;

@JsonApiResource(type = "articles")
public record NewArticle(
    @JsonApiId String id,
    @JsonApiLocalId String localId,
    @JsonApiAttribute String title
) {}
```

With `new NewArticle(null, "draft-1", draft.title())`, `writeCreateDocument` adds
`"lid": "draft-1"` to `data` and omits `id`. Reading it with `readCreate` gives you
`localId()` equal to `"draft-1"` and `id()` equal to `null`.

A [relationship](https://jsonapi.org/format/1.1/#document-resource-object-relationships)
can refer back to the primary article by its `type` and `lid`.
[Included resources](https://jsonapi.org/format/1.1/#document-compound-documents) and
references to other resources still need IDs.

### Omit both identifiers from a create DTO

Only `readCreate` and `readCreateWithSources` accept a resource DTO with neither identifier:

```java
@JsonApiResource(type = "articles")
public record ArticleCreateRequest(@JsonApiAttribute String title) {}
```

Both methods validate supplied identifiers even if the DTO has no matching property.
Unmapped identifiers stay unbound and their source is `UNRESOLVED`, with no pointer.
`CreateIdPolicy.REJECT` still applies.

## Return a null resource {#write-an-absent-resource}

Use `writeNullableOne` to return [explicit `null` primary data](https://jsonapi.org/format/1.1/#document-top-level)
when a single resource is absent:

```java
String absentJson = api.resources().writeNullableOne(null, Article.class);
```

`absentJson` is `{"data":null}`. Always pass the declared Java type, including type arguments
for generic DTOs. A non-null value must be assignable to that type.
Even for `null`, the library checks
[include paths and sparse fieldsets](query-and-representation.md#validate-the-selection-before-changing-data)
against the declared type. An explicit include request adds `"included": []`; otherwise
`included` is absent.

## Add an author to the article {#write-relationships-read-linkage}

Add an `author` relationship with `@JsonApiRelationship`.
Use `Person` to write an author you've already loaded and
`ResourceIdentifier` to read the author's [linkage](https://jsonapi.org/format/1.1/#document-resource-object-linkage).

```java
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;

@JsonApiResource(type = "people")
public record Person(
    @JsonApiId String id,
    @JsonApiAttribute String name
) {}

@JsonApiResource(type = "articles")
public record ArticleWithAuthor(
    @JsonApiId String id,
    @JsonApiAttribute String title,
    @JsonApiRelationship Person author
) {}

@JsonApiResource(type = "articles")
public record ArticleView(
    @JsonApiId String id,
    @JsonApiAttribute String title,
    @JsonApiRelationship ResourceIdentifier author
) {}
```

To return Ada's article from `GET /articles/1`, pass an `ArticleWithAuthor` to `writeOne`:

```java
Person ada = new Person("p1", "Ada");
ArticleWithAuthor article = new ArticleWithAuthor(created.id(), created.title(), ada);
String articleJson = api.resources().writeOne(article);
```

By default, `writeOne` adds this `relationships` member to the article:

```json
{
  "relationships": {
    "author": {
      "data": { "type": "people", "id": "p1" }
    }
  }
}
```

Read the full document with `readOne`:

```java
ArticleView articleView = api.resources().readOne(articleJson, ArticleView.class);
ResourceIdentifier author = articleView.author();
```

`author` holds the [resource identifier](https://jsonapi.org/format/1.1/#document-resource-identifier-objects)
for `people` / `p1`. To send Ada's name too, [include the author](query-and-representation.md#include-a-related-resource).
On reads, `included` stays separate from `author`.

You can also read `ResourceIdentifier` in an `Optional`, collection or array.
For a custom Java type, [configure a linkage mapper](configuration.md#custom-relationship-linkage-targets).

!!! warning "Mapped relationships carry data"
    Every selected DTO relationship has `data`. A null to-one value becomes
    `"data": null`; an empty to-many value becomes `"data": []`. An empty optional is not a
    links-only relationship. Use the [document path](relationships-and-documents.md#links-only-and-meta-only-relationships)
    when relationship `data` must be absent.

### Use typed resource references {#typed-resource-references}

Use `ResourceReference<Person, String>` if the same DTO must accept either a person's ID
or a `Person`. The second type argument matches `Person.id()` (box primitive IDs).

```java
import com.kazforge.jsonapi.mapping.ResourceReference;

@JsonApiResource(type = "articles")
public record ArticleWithAuthorRef(
    @JsonApiId String id,
    @JsonApiRelationship ResourceReference<Person, String> author
) {}
```

`ResourceReference.ofId("p1")` and `ResourceReference.ofResource(ada)` write the same
linkage. Only the latter can [include Ada](query-and-representation.md#including-typed-references).
Load the `Person` when the client asks for the author's details.

For a to-one relationship that may be empty, you can use `Optional`.
`List`, `Set`, and array values can mix both forms in encounter order.

`readOne` and `readCreate` produce `ResourceReference.ById` even when Ada is in `included`.
Declare `ResourceReference.ById<Person, String>` directly to call `author().id()` on input.
If `Person.id()` returns a `UUID`, use `ResourceReference<Person, UUID>` instead.
For identifier metadata or local IDs, see [typed linkage](relationships-and-documents.md#typed-linkage).

## Read and write collections {#collections-and-shape}

Use `writeMany` to put an [array of resources](https://jsonapi.org/format/1.1/#fetching-resources-responses-200)
in `data`. Read it back with `readMany`, passing the element type:

```java
import java.util.List;

List<Article> articles = List.of(
    created,
    new Article("2", "Choosing resource relationships")
);
String collectionJson = api.resources().writeMany(articles);
List<Article> listed = api.resources().readMany(collectionJson, Article.class);
```

`listed` contains articles `"1"` and `"2"` in order. An empty list writes `{"data":[]}`
and reads back as an empty list. Even for one article, `readMany` requires an array and
`readOne` requires an object. For absent or `null` data, linkage or errors, use
[the document API](relationships-and-documents.md#preserve-document-state).

## Add metadata and links to a response {#top-level-state}

To add a request ID to the response, put [metadata](https://jsonapi.org/format/1.1/#document-meta)
in a `DocumentEnvelope` and pass it to `writeOne` through `ResourceWriteOptions`:

```java
import com.kazforge.jsonapi.api.ResourceWriteOptions;
import com.kazforge.jsonapi.core.model.Meta;
import com.kazforge.jsonapi.document.DocumentEnvelope;
import java.util.Map;

Meta requestMeta = Meta.of(Map.of("request", "req-7"));
DocumentEnvelope envelope = DocumentEnvelope.ofMeta(requestMeta);
ResourceWriteOptions options = ResourceWriteOptions.defaults()
    .withEnvelope(envelope);

String envelopeJson = api.resources().writeOne(created, options);
```

This adds `"meta": {"request": "req-7"}` alongside `data`. An envelope can also supply
top-level `links` and `jsonapi`. The same options work with `writeNullableOne`.
Use `readOneDocument` to get both the article and the request ID:

```java
import com.kazforge.jsonapi.api.ResourceDocument;

ResourceDocument<Article> result = api.resources().readOneDocument(envelopeJson, Article.class);
Article primaryArticle = result.resource();
Meta documentMeta = result.meta();
```

`primaryArticle.id()` is `"1"` and `documentMeta` contains the request ID `"req-7"`.
For a collection, use `readManyDocument`. Both methods return `included` resources as
validated `ResourceObject` values.

## Build an update request on the client {#author-an-update-document}

Use `writeUpdateDocument` for an [update request](https://jsonapi.org/format/1.1/#crud-updating).
Pass the expected `type` and `id` when you know the target:

```java
import com.kazforge.jsonapi.core.validation.EndpointIdentity;

EndpointIdentity target = new EndpointIdentity("articles", "1");
String updateJson = api.resources().writeUpdateDocument(created, target);
```

`updateJson` matches `responseJson`. A different type or ID fails validation.
Choose the fields to send. `writeUpdateDocument` doesn't check which values changed.
To clear an attribute, send an explicit `null`. With `@JsonInclude(NON_NULL)`, Jackson omits
null attributes, so the server leaves them unchanged.

On the server, [read the PATCH request](patches.md) to find out which fields the client sent.

## Troubleshoot missing fields {#naming-and-failures}

If a field is missing, check the name in the client's fieldset against the JSON name.
Then check that [Jackson](configuration.md#configure-jackson-first) can see the property.
Jackson ignores a hidden property even if it has `@JsonApiAttribute`.

<!-- x-release-please-start-version -->
See [Diagnostics](diagnostics.md#what-failed) to distinguish invalid documents from DTO mapping
failures. For generic types and stream overloads, see
[`JsonApiResources`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.3.0/com/kazforge/jsonapi/api/JsonApiResources.html)
in the API reference. Streams you supply stay open.
<!-- x-release-please-end -->
