---
title: "Parse JSON:API queries, includes, and sparse fieldsets"
description: "Parse JSON:API include, fields, and sort parameters in Java, then apply representation selection and policy. Query execution stays with your application."
---

# Parse JSON:API queries, includes, and sparse fieldsets {#query-and-representation}

A client wants the second page of published articles, sorted by title in descending order.
For each article it asks for the title and author, with the author's details in `included`.

Your application uses `filter`, `sort` and `page` to find the articles. Core uses
[`include`](https://jsonapi.org/format/1.1/#fetching-includes) and
[`fields`](https://jsonapi.org/format/1.1/#fetching-sparse-fieldsets) to write the response.

## Parse a request

Add `com.kazforge:jsonapi-java-query` at the same version as your adapter. The parser runs
independently of Jackson and your HTTP framework. Pass the original query string to `parseRaw`:

```java
import com.kazforge.jsonapi.query.JsonApiQuery;
import com.kazforge.jsonapi.query.JsonApiQueryParser;

String requestQuery =
    "?include=author&fields[articles]=title,author&sort=-title&page[number]=2&filter[status]=published";

JsonApiQueryParser parser = new JsonApiQueryParser();
JsonApiQuery query = parser.parseRaw(requestQuery);
```

`query` exposes the parsed representation selection, sort directives, and opaque parameter lists:

| `JsonApiQuery` accessor | Value for `requestQuery` |
|-------------------------|--------------------------|
| `query.selection().includePaths()` | `[IncludePath.of("author")]` (`includeRequested()` is `true`) |
| `query.selection().fieldsets()` | `Map.of("articles", List.of("title", "author"))` |
| `query.sortFields()` | `List.of(SortField.descending("title"))` |
| `query.pageParameters()` | `Map.of("page[number]", List.of("2"))` |
| `query.filterParameters()` | `Map.of("filter[status]", List.of("published"))` |
| `query.unprocessedParameters()` | `Map.of()` |

### When your framework has already decoded the parameters

Use `parseDecoded` to avoid decoding the values twice. For the rest of the guide we'll
focus on the two parameters that control the response:

```java
import java.util.List;
import java.util.Map;

Map<String, List<String>> parameters = Map.of(
    "include", List.of("author"),
    "fields[articles]", List.of("title,author")
);
JsonApiQuery selected = parser.parseDecoded(parameters);
```

Both examples give you the same `selection()`. Each `include`, `sort` or `fields[TYPE]`
parameter can occur once. Separate multiple names with commas and use the exact JSON names.
The parser does not trim names and distinguishes an empty value such as `include=`
or `fields[articles]=` from an omitted parameter.

A `QueryAllowList` can restrict include paths, fieldset names and sort fields (regardless of
direction) during parsing. Check the caller's access to resources and fields separately.

## Apply selection with policy

The [configuration example](configuration.md#representation-policy) builds `selectedApi` once.
Its policy allows clients to include the author and request `articles.title`, `articles.author`
and `people.name`. Pass the client's selection to `ResourceWriteOptions` for this response.

### Include a related resource

Use `Person`, `ArticleWithAuthor` and `ArticleView` from
[Resources](resources.md#write-relationships-read-linkage). For a single request to
`GET /articles/1?include=author&fields[articles]=title,author`, check access and load the
article and its author. Then write the response:

```java
import com.kazforge.jsonapi.api.ResourceWriteOptions;

Person ada = new Person("p1", "Ada");
ArticleWithAuthor article = new ArticleWithAuthor(
    "1",
    "Working with JSON:API",
    ada
);
ResourceWriteOptions options = ResourceWriteOptions.defaults()
    .withSelection(selected.selection());

String json = selectedApi.resources().writeOne(article, options);
```

`json` contains both the primary article in `data` and the author resource in `included`:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    },
    "relationships": {
      "author": {
        "data": {
          "type": "people",
          "id": "p1"
        }
      }
    }
  },
  "included": [
    {
      "type": "people",
      "id": "p1",
      "attributes": {
        "name": "Ada"
      }
    }
  ]
}
```

The [ordinary article response](resources.md#write-relationships-read-linkage) already
identifies Ada in `data.relationships.author.data`. Adding `include=author` gives the client
her name too. Core writes the `Person` you supplied in `included[0]`.

When you read the response, `readOneDocument` gives you both parts:

```java
import com.kazforge.jsonapi.api.ResourceDocument;
import com.kazforge.jsonapi.core.model.ResourceObject;

ResourceDocument<ArticleView> result = selectedApi.resources().readOneDocument(
    json,
    ArticleView.class
);
ArticleView primaryArticle = result.resource();
List<ResourceObject> included = result.included();
```

`primaryArticle.author()` holds the identifier for `people` / `p1`. Look in `included`
for the separate `ResourceObject` with Ada's name.

!!! warning "Check access before loading related resources"
    Authorize the requested resources and fields in your application. Keep the runtime policy
    restrictive even if a broader `allowAll()` policy would let a particular query through.

### Omit attributes or relationships with sparse fieldsets

To return just the title, ask for `?fields[articles]=title`. This fieldset applies to every
article in `data` and `included`. Other types keep all their mapped fields unless the client
supplies a fieldset for them too.

```java
JsonApiQuery titleOnlyQuery = parser.parseRaw("?fields[articles]=title");
ResourceWriteOptions titleOnlyOptions = ResourceWriteOptions.defaults()
    .withSelection(titleOnlyQuery.selection());

String titleOnlyJson = selectedApi.resources().writeOne(
    article,
    titleOnlyOptions
);
```

Because `author` is omitted from `fields[articles]`, the writer skips `article.author()` and omits
`"relationships"` from `data`:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    }
  }
}
```

To return the author identifier alone, request `?fields[articles]=author`.
The response omits `attributes` because the client selected only a relationship.

```java
JsonApiQuery authorOnlyQuery = parser.parseRaw("?fields[articles]=author");
ResourceWriteOptions authorOnlyOptions = ResourceWriteOptions.defaults()
    .withSelection(authorOnlyQuery.selection());

String authorOnlyJson = selectedApi.resources().writeOne(
    article,
    authorOnlyOptions
);
```

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "relationships": {
      "author": {
        "data": {
          "type": "people",
          "id": "p1"
        }
      }
    }
  }
}
```

An explicitly empty fieldset (`?fields[articles]=`) selects neither attributes nor relationships,
writing only `"type": "articles"` and `"id": "1"` inside `data`. Resource identity (`type`, `id`,
`lid`) and `@JsonApiMeta` resource metadata are outside sparse-fieldset filtering.

### Combine `include` with a sparse fieldset

Inclusion and sparse fieldsets are evaluated per resource type. A request can include `author`
while omitting `author` from `fields[articles]`:

```java
JsonApiQuery combinedQuery = parser.parseRaw(
    "?include=author&fields[articles]=title"
);
ResourceWriteOptions combinedOptions = ResourceWriteOptions.defaults()
    .withSelection(combinedQuery.selection());

String combinedJson = selectedApi.resources().writeOne(
    article,
    combinedOptions
);
```

The client gets the article title and Ada's details. The article itself has no
`relationships` member. A separate `fields[people]` parameter would control which fields
appear on Ada's resource:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    }
  },
  "included": [
    {
      "type": "people",
      "id": "p1",
      "attributes": {
        "name": "Ada"
      }
    }
  ]
}
```

This is the [sparse fieldset exception to full linkage](https://jsonapi.org/format/1.1/#document-compound-documents).
The writer knows why the link to Ada is missing. A reader given only the JSON lacks that
information and reports `FULL_LINKAGE_VIOLATION`. If you know which links the fieldset removed,
pass those exemptions to `ValidationContext.defaults().withSparseFieldsetLinkageExemptions(...)`
when [reading the document](relationships-and-documents.md#preserve-document-state) with
`api.documents().read(...)`.

### Include typed references {#including-typed-references}

With [typed references](resources.md#typed-resource-references), the declared resource type
defines the include path. Supply the full resource at every non-null reference along that path,
even if a fieldset hides the link or the same person appears elsewhere in the document.
An ID alone fails the write with `INCLUDED_RESOURCE_NOT_MATERIALIZED`. If the requested
relationship is empty and there are no other resources to include, the response has `"included": []`.

### Validate the selection before changing data

Suppose a client misspells `include=author` as `include=auther` on a PATCH request.
If you wait until you write the response to check the path, the edit may already be saved. Validate the selection **before saving**. Here's the check for the valid
`include=author` selection from the example above:

```java
selectedApi.resources().validateRepresentation(ArticleWithAuthor.class, selected.selection());
```

Pass the declared response type, keeping any generic arguments. For a collection use its
element type. For a nullable response use the underlying type. Reuse this runtime and selection
when you write the response.

| When | What gets checked |
| --- | --- |
| Before saving | The primary fieldset, include paths, depth and fieldsets on each mapped type along those paths |
| When writing | Runtime subtypes and values, missing related objects, identity conflicts and the actual number of included resources |

The first check needs only the declared types. It works even if a relationship will be null,
empty or hidden by a fieldset. If two mappings share a JSON:API type, both must accept the
requested fields when the paths reach both. Core skips fieldsets for types outside those
paths. A raw identifier at the end of a path supplies no target schema.

For a selection error, `JsonApiMappingException.parameterName()` identifies `include` or
`fields[TYPE]`. A custom runtime without this check throws `UnsupportedOperationException`
even for an empty selection.

## What stays with the application

| Parameter | Library result | Application work |
|-----------|----------------|------------------|
| `include`, `fields[TYPE]` | Representation selection | Authorize, load permitted data, apply runtime policy |
| `sort` | Ordered field/direction values | Map permitted names to actual query ordering |
| `page`, `filter`, unknown parameters | Ordered opaque value lists | Define semantics, validate values, execute queries |

The parser keeps repeated values for opaque parameters in request order. Your application
builds page links and chooses HTTP statuses. On a parse failure, check
`JsonApiQueryException.diagnostic()` and [`parameterName()`](diagnostics.md#query-parameters).
See [Build an error response](diagnostics.md#build-an-application-owned-error-response)
for an example that returns `source.parameter`.

<!-- x-release-please-start-version -->
See [`JsonApiQueryParser`](https://www.javadocs.dev/com.kazforge/jsonapi-java-query/1.2.0/com/kazforge/jsonapi/query/JsonApiQueryParser.html)
and [`RepresentationPolicy`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/representation/RepresentationPolicy.html)
for exact parsing and policy contracts.
<!-- x-release-please-end -->
