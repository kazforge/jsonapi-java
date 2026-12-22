---
title: "Configure the JSON:API Jackson runtime"
description: "Configure jsonapi-java with Jackson 3: identifier conversion, relationship linkage mappers, representation policy, and resource link decorators."
---

# Configure the JSON:API Jackson runtime {#configuration}

If the [first example](getting-started.md#configure-a-runtime) already gives you the JSON you
want, keep `JsonApiJackson3.jsonApi(mapper)`. It uses the built-in ID conversions and relationship
types. By default, the writer rejects requested include paths and omits `links` and
`jsonapi` unless you supply them.

Use `JsonApiJackson3.builder(mapper)` to change those defaults. For example, you can allow
clients to [include the article's author](#representation-policy) or
[add a self link](#resource-link-decorators) to each article.

## Choose the configuration scope

| Configure once | Supply with each request |
| --- | --- |
| Jackson naming and conversion rules | Which fields and related resources the client requested |
| ID conversion and relationship mappers | Document links, metadata and version overrides |
| Allowed fields, includes and traversal limits | The expected type and ID for an update |
| Link decorators and the default document version | How to interpret and validate the document |

Build `JsonApi` once and share it across threads. Configure the mutable builder during setup.
The runtime reuses your callbacks, so make them thread-safe and keep request data out of them.

Each example starts with a fresh `builder` from the next section. Reuse
[`Article`](getting-started.md#read-and-write-an-article) and the
[author records](resources.md#write-relationships-read-linkage) where needed.

## Configure Jackson first

Suppose clients expect `body_text` for the `bodyText` attribute of this draft:

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;

@JsonApiResource(type = "articles")
public record ArticleDraft(
    @JsonApiId String id,
    @JsonApiAttribute String title,
    @JsonApiAttribute String bodyText
) {}
```

Set the naming strategy before passing the mapper to the builder:

```java
import com.kazforge.jsonapi.api.JsonApi;
import com.kazforge.jsonapi.jackson3.JsonApiJackson3;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.json.JsonMapper;

JsonMapper mapper = JsonMapper.builder()
    .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
    .build();
var builder = JsonApiJackson3.builder(mapper);
JsonApi api = builder.build();

ArticleDraft draft = new ArticleDraft("1", "Working with JSON:API", "A draft");
String draftJson = api.resources().writeOne(draft);
```

With no optional builder settings, `builder.build()` uses the same defaults as
`JsonApiJackson3.jsonApi(mapper)`. With `SNAKE_CASE`, `draftJson` looks like this:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API",
      "body_text": "A draft"
    }
  }
}
```

Reading `draftJson` with `api.resources().readOne(draftJson, ArticleDraft.class)` maps
`body_text` back to `bodyText`. Use the JSON name `body_text` in sparse fieldsets and
field policies.

Jackson decides which properties are visible and how to create objects. Annotate each
attribute you want to expose. JSON:API annotations cannot restore a property Jackson ignores.

Configure mix-ins, serializers and deserializers before creating the runtime.
`JsonApiJackson3` derives its own mappers from yours, leaving the original unchanged.
If you change the mapper later, create a new runtime to pick up the changes.

## Identifier conversion

For a [UUID](resources.md#use-a-uuid-in-the-dto), keep the default converter.
It calls `toString()` on writes and passes the JSON string to Jackson on reads.
Jackson converts that string to the declared Java type.

If clients know article `"7"` as `"ref-7"`, teach the runtime how to convert it in both directions:

```java
import com.kazforge.jsonapi.mapping.IdentifierConverter;

IdentifierConverter references = new IdentifierConverter() {
    @Override
    public String convert(Object value) {
        return value == null ? null : "ref-" + value;
    }

    @Override
    public Object parse(String wire) {
        if (wire == null || !wire.startsWith("ref-") || wire.length() == 4) {
            throw new IllegalArgumentException("Expected a ref- identifier");
        }
        return wire.substring(4);
    }
};
JsonApi api = builder.identifierConverter(references).build();

Article article = new Article("7", "Working with JSON:API");
String refJson = api.resources().writeOne(article);
```

`refJson` carries `"ref-7"` in `data.id`:

```json
{
  "data": {
    "type": "articles",
    "id": "ref-7",
    "attributes": {
      "title": "Working with JSON:API"
    }
  }
}
```

Read that document back into `Article`:

```java
Article readBack = api.resources().readOne(refJson, Article.class);
```

`readBack.id()` is `"7"` and `readBack.title()` is `"Working with JSON:API"`.
Choose a format that works for every resource sharing this runtime, including people.

| Where the ID appears | How the runtime handles it |
| --- | --- |
| Mapped `id` and `lid` properties | Formats each separately on writes, including related objects. Calls `parse` on reads and PATCH binding. Neither ID substitutes for the other. |
| Raw `ResourceIdentifier` | Keeps the supplied strings in both directions. |
| [Typed reference](resources.md#typed-resource-references) | Formats the persistent ID for both variants. On input, checks the resource type and passes the parsed ID to Jackson for conversion using the target's ID property. |

Typed references work with the converter alone. Register a linkage mapper if you want to
bind the identifier to a class of your own.

## Custom relationship linkage targets

The default reader supports `ResourceIdentifier`, including optional values, collections
and arrays. To read the author as an `AuthorReference`, use it as the relationship type:

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiResource;

public record AuthorReference(String type, String id) {}

@JsonApiResource(type = "articles")
public record ArticleReferenceView(
    @JsonApiId String id,
    @JsonApiAttribute String title,
    @JsonApiRelationship AuthorReference author
) {}
```

Register a `RelationshipLinkageMapper` for `AuthorReference` and read the
`articleJson` document from [Resources](resources.md#write-relationships-read-linkage):

```java
import com.kazforge.jsonapi.core.model.RelationshipData;
import com.kazforge.jsonapi.jackson3.mapping.RelationshipLinkageMapper;
import java.util.Map;

RelationshipLinkageMapper authorReferences = (linkage, targetType) -> {
    if (!(linkage instanceof RelationshipData.SingleLinkage single)) {
        throw new IllegalArgumentException("Expected one author reference");
    }
    var identifier = single.identifier();
    return new AuthorReference(identifier.type(), identifier.id());
};
JsonApi api = builder
    .linkageMappers(Map.of(AuthorReference.class, authorReferences))
    .build();

ArticleReferenceView view = api.resources().readOne(
    articleJson,
    ArticleReferenceView.class
);
AuthorReference author = view.author();
```

`author` now holds `new AuthorReference("people", "p1")`. Register the mapper under the Java
type you want back, here `AuthorReference.class`. This example handles one author. To use
the same class for co-authors, handle to-many linkage too.

The mapper converts relationship identifiers on reads and when binding PATCH requests.
Its `targetType` argument is a Jackson `tools.jackson.databind.JavaType`. To return an author's
details, load the person in your application and include them when writing the response.

## Representation policy

Set `representationPolicy` to permit inclusion, restrict requested field names, or change traversal
limits. Policy controls what a request may select; pass the actual selection separately on each write.

| Setting | Default | Effect |
|---------|---------|--------|
| `includePolicy` | `IncludePolicy.denyAll()` | Rejects requested include traversal; relationship identifiers are still written |
| `fieldPolicy` | `FieldPolicy.allowAll()` | Permits every selected **mapped** sparse-fieldset name, not arbitrary unknown names |
| `maxIncludeDepth` | `10` | Maximum number of segments in an include path (`author` is 1; `author.articles` is 2) |
| `maxIncludedResources` | `100` | Maximum distinct resources emitted in `included`, not the primary-resource count |

Both limits must be zero or greater. A depth of zero rules out nonempty include paths.
A count of zero rules out included resources. The writer counts each identity once and fails
the write if a limit is exceeded.

For the [article example](resources.md#write-relationships-read-linkage), allow clients to
include an author and request the article title, author relationship and person's name:

```java
import com.kazforge.jsonapi.representation.FieldAllowance;
import com.kazforge.jsonapi.representation.FieldPolicy;
import com.kazforge.jsonapi.representation.IncludePolicy;
import com.kazforge.jsonapi.representation.RelationshipAllowance;
import com.kazforge.jsonapi.representation.RepresentationPolicy;
import java.util.Set;

RepresentationPolicy policy = RepresentationPolicy.defaults()
    .withIncludePolicy(IncludePolicy.allowing(Set.of(
        RelationshipAllowance.of("articles", "author")
    )))
    .withFieldPolicy(FieldPolicy.allowing(Set.of(
        FieldAllowance.of("articles", "title"),
        FieldAllowance.of("articles", "author"),
        FieldAllowance.of("people", "name")
    )))
    .withMaxIncludeDepth(1)
    .withMaxIncludedResources(10);
JsonApi selectedApi = builder.representationPolicy(policy).build();
```

Clients can now request `include=author&fields[articles]=title,author`. Without `include`,
the `author` relationship still carries Ada's identifier. [Write a response](query-and-representation.md#apply-selection-with-policy)
using `selectedApi` to see both the article and its author.

Each step in a path needs permission. To support `author.articles`, also allow `articles`
on `people` and raise the depth limit to at least two. Use the JSON names for relationships
and fields. The writer rejects unknown or denied names.

!!! warning "Authorize access before writing the response"
    Field policy checks only the names the client requests. **Omitting the fieldset writes
    all mapped fields**, even with `FieldPolicy.denyAll()`. Choose a DTO that exposes only
    data this caller can see.

    An empty fieldset selects no attributes or relationships, so there are no field names
    to check. Identity and resource metadata are independent of the fieldset.

## Resource link decorators

To add `/articles/1` as a self link to the [article](getting-started.md#read-and-write-an-article),
register a decorator for `Article.class`. The registry starts empty.

```java
import com.kazforge.jsonapi.core.model.Link;
import com.kazforge.jsonapi.core.model.Links;
import com.kazforge.jsonapi.mapping.ResourceDecoration;
import com.kazforge.jsonapi.mapping.ResourceDecoratorRegistry;
import java.util.Map;

ResourceDecoratorRegistry decorators = ResourceDecoratorRegistry.builder()
    .register(Article.class, article -> ResourceDecoration.ofLinks(
        Links.ofLinks(Map.of(
            "self", new Link.StringLink("/articles/" + article.id())
        ))
    ))
    .build();
JsonApi api = builder.decorators(decorators).build();

String decoratedJson = api.resources().writeOne(
    new Article("1", "Working with JSON:API")
);
```

Writing article `"1"` now adds a resource-level `links` object inside `data`:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    },
    "links": {
      "self": "/articles/1"
    }
  }
}
```

This example assumes IDs are safe to use in a URL path. Encode other IDs when building the URI.
The registry matches the exact raw Java class, so register subclasses separately.

Decorators add links to resources and existing relationships. They leave linkage, metadata,
inclusion and document links unchanged. To create a relationship containing only links,
use the [document model](relationships-and-documents.md#links-only-and-meta-only-relationships).

For a Java property `author` exposed as `article-author`, use `author` in
`ResourceDecoration.builder().relationship(...)`. Use `article-author` in fieldsets and
include paths.

## Optional document version default

By default, the runtime injects no `jsonapi` object. Set `jsonApiVersion` if your resource documents
should advertise a protocol version when the write does not explicitly supply that object:

```java
JsonApi api = builder.jsonApiVersion("1.1").build();

String versionedJson = api.resources().writeOne(
    new Article("1", "Working with JSON:API")
);
```

`versionedJson` includes `"jsonapi": {"version": "1.1"}` at the document root:

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "Working with JSON:API"
    }
  },
  "jsonapi": {
    "version": "1.1"
  }
}
```

This default applies to `api.resources()` writes, including collections and create/update authoring.
`api.documents()` and `api.relationships()` writes do not inherit this default.

A `DocumentEnvelope` with only `links` or `meta` inherits the default, as does
`ResourceWriteOptions.defaults()`. Supplying a `JsonApiObject` replaces the whole default
for that write. For example, pass `JsonApiObject.empty()` to return an empty object:

```java
import com.kazforge.jsonapi.api.ResourceWriteOptions;
import com.kazforge.jsonapi.core.model.JsonApiObject;
import com.kazforge.jsonapi.document.DocumentEnvelope;

JsonApiObject explicit = JsonApiObject.empty();
ResourceWriteOptions options = ResourceWriteOptions.defaults()
    .withEnvelope(DocumentEnvelope.ofJsonApi(explicit));

String json = api.resources().writeOne(new Article("1", "Working with JSON:API"), options);
```

The result contains `"jsonapi": {}` with the same `data`. The version describes the JSON:API
protocol. Your HTTP layer handles content negotiation, extensions and profiles separately.

## Choose options for one request {#supply-operation-scoped-values-at-the-call}

`ResourceWriteOptions.defaults()` leaves the selection and document members unspecified.
An explicit empty fieldset or include request has its own meaning. These examples show where
to supply each option:

| Per-operation value | Task |
|---------------------|------|
| Include paths, sparse fieldsets, and `ResourceWriteOptions` | [Apply selection with policy](query-and-representation.md#apply-selection-with-policy) |
| Document links, meta, and explicit `jsonapi` | [Add metadata and links](resources.md#top-level-state) |
| Expected identity for update writes | [Build an update request](resources.md#author-an-update-document) |
| Expected identity for validated PATCH reads | [Validate endpoint identity](patches.md#validate-endpoint-identity) |
| Explicit document read/validation context | [Preserve document state](relationships-and-documents.md#preserve-document-state) |

For requirements beyond these `JsonApi` settings, see
[Which API should I use?](relationships-and-documents.md#ordinary-or-advanced)
and the relevant Javadoc.
