---
title: "Read JSON:API PATCH updates with omission and null presence"
description: "Read JSON:API partial updates into Java PATCH schemas. Distinguish omitted members,
explicit null, and supplied values without applying changes to entities."
---

# Read JSON:API PATCH updates with omission and null presence {#patch}

Bind the request to a PATCH DTO, then apply the values the client sent. The examples use the `JsonApi`
instance from [runtime setup](getting-started.md#configure-a-runtime). For the rules on what a client
can update, see [Updating Resources in JSON:API 1.1](https://jsonapi.org/format/1.1/#crud-updating).

## Authoring updates versus reading partial updates

Use `api.patches().readPatch(...)` to read an incoming update. To create a request to send, use
[`api.resources().writeUpdateDocument(...)`](resources.md#author-an-update-document). Your
application applies the update and handles authorization, business rules, and persistence.

## Typed update presence {#typed-update-presence}

Choose presence per attribute. A nullable reference such as `Boolean`, `Integer`, or `String`
represents two states. Java `null` means the client omitted the attribute. Apply any supplied
value, including `false`, `0`, or an empty list. A supplied JSON `null` or a value converted to
Java `null` fails with `UNSUPPORTED_ATTRIBUTE_VALUE` at the attribute path. Use
`PatchPresence<T>` for attributes that also accept explicit null.

```java
@JsonApiResource(type = "items")
record Item(@JsonApiId String id, @JsonApiAttribute Boolean checked,
            @JsonApiAttribute PatchPresence<String> note) {}

Item patch = api.patches().readPatch(
    """
    {"data":{"type":"items","id":"42","attributes":{"checked":false}}}
    """, Item.class);
// patch.checked() is false and patch.note().isOmitted() is true.
```

The same calls accept a DTO with only ordinary attributes. Use readable, writable properties
with matching types, side-effect-free accessors and constructors that preserve nulls. Primitive
attributes, ordinary `Optional` fields and property-level converters are unsupported. A default
that turns an omitted attribute into a value fails with `INVALID_PATCH_PROPERTY_TYPE`.
Application validation still sees omitted ordinary fields as null. When reusing a DTO with
required fields, select appropriate validation groups.

### Three states with PatchPresence

Leave the resource ID unwrapped. Relationships and meta still require wrappers.

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.patch.PatchPresence;

@JsonApiResource(type = "articles")
public record ArticlePatch(
    @JsonApiId String id,
    @JsonApiAttribute PatchPresence<String> title,
    @JsonApiAttribute PatchPresence<String> subtitle
) {}
```

| Client sends | Java value | What to do |
| --- | --- | --- |
| No member | `Omitted` | Keep the current value |
| JSON `null` | `Present(null)` | Clear the field if allowed |
| A value | `Present(value)` | Apply the supplied value |

For `PatchPresence<Optional<T>>`, JSON `null` becomes `Present(Optional.empty())`. An omitted member
is still `Omitted`.

### Use your own presence wrapper

If your application already owns a generic presence wrapper, mark its two properties explicitly.
The Jackson 3 PATCH reader accepts it alongside `PatchPresence` and ordinary attributes.

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;
import com.kazforge.jsonapi.annotation.JsonApiResource;

@JsonApiPatchPresence
record Field<T>(@JsonApiPatchPresence.Flag boolean supplied,
                @JsonApiPatchPresence.Value T content) {}

@JsonApiResource(type = "articles")
record Edit(@JsonApiId String id, @JsonApiAttribute Field<String> title) {}

Edit edit = api.patches().readPatch(body, Edit.class);
```

An omitted title gives `Field(false, null)`, explicit null gives `Field(true, null)`, and
`"New"` gives `Field(true, "New")`. Use one resolved type argument. The two components can have
any names and either order. Records use the canonical constructor.

For an immutable class, mark two Jackson-visible getters or final fields instead. Use final
instance fields and one explicit `@JsonCreator(mode = JsonCreator.Mode.PROPERTIES)` constructor or static
factory with two matching `@JsonProperty` parameters. A factory such as
`static <U> Field<U> of(boolean supplied, U content)` must use the same type variable for
the payload and result. Setters, builders and delegating creators are unsupported.

Creators and accessors must preserve both states of the flag and accept a nullable payload.
Jackson converts the payload once, including any configured null value. The same recursion
and replacement rules apply to all wrappers.

For Jakarta Validation constraints on `T`, register a `ValueExtractor` for your wrapper that
emits the payload only when supplied, including explicit null.

### Three basic update requests

The article starts with the title “Working with JSON:API” and the subtitle “A practical introduction.”
This first request changes the title and leaves the subtitle alone. Use the other two request bodies
with the same binding and application code.

#### 1. Omitted field and supplied replacement

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "title": "A practical JSON:API guide"
    }
  }
}
```

#### 2. Explicit `null` on a nullable attribute

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "subtitle": null
    }
  }
}
```

#### 3. Supplied value on a nullable attribute

```json
{
  "data": {
    "type": "articles",
    "id": "1",
    "attributes": {
      "subtitle": "Second edition"
    }
  }
}
```

### Inspect and apply changes in application code

Pass the JSON request body as `body`. In this example the application requires a title but allows a
missing subtitle.

```java
ArticlePatch patch = api.patches().readPatch(body, ArticlePatch.class);
String currentTitle = "Working with JSON:API";
String currentSubtitle = "A practical introduction";

String nextTitle = switch (patch.title()) {
    case PatchPresence.Omitted<String> ignored -> currentTitle;
    case PatchPresence.Present<String> supplied -> {
        if (supplied.value() == null) {
            throw new IllegalArgumentException("title cannot be null");
        }
        yield supplied.value();
    }
};

String nextSubtitle = switch (patch.subtitle()) {
    case PatchPresence.Omitted<String> ignored -> currentSubtitle;
    case PatchPresence.Present<String> supplied -> supplied.value();
};
```

With the first body, `nextTitle` changes and `nextSubtitle` stays as it was. With the second body,
`nextSubtitle` becomes null. With the third, it becomes the new subtitle. Persist the result only
after your application checks pass.

## Relationships replace linkage {#relationships-replace-linkage}

A relationship update changes which resources are linked. It does not update the author's name or
fetch the author. A supplied relationship needs `data`; omit the relationship to leave its linkage
unchanged. See [Updating Relationships](https://jsonapi.org/format/1.1/#crud-updating-relationships).

```java
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiRelationship;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.core.model.ResourceIdentifier;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;

@JsonApiResource(type = "articles")
public record ArticleRelationshipsPatch(
    @JsonApiId String id,
    @JsonApiRelationship PatchPresence<ResourceIdentifier> author,
    @JsonApiRelationship PatchPresence<List<ResourceIdentifier>> reviewers
) {}
```

For [typed resource references](resources.md#typed-resource-references), the same presence rules
apply. A clearable author can use `PatchPresence<ResourceReference.ById<Person, UUID>>`; reviewers
can use `PatchPresence<List<ResourceReference<Person, UUID>>>`. Source attribution can identify
ordered paths such as `author.id` and `reviewers.0.id`. Unordered or custom bindings may leave the
position unresolved.

### Replace a to-one relationship and omit another

With `"relationships": {"author": {"data": {"type": "people", "id": "p4"}}}`, replace the author link
and keep the reviewers.

### Set to-one linkage to `null`

Use `"author": {"data": null}` to clear the author link.

### Replace to-many linkage with an empty array

Use `"reviewers": {"data": []}` to clear all reviewer links. A nonempty array replaces the whole list.
`ResourceIdentifier` preserves per-identifier `meta`; a plain `ResourceReference` rejects it with
`UNSUPPORTED_REFERENCE_IDENTIFIER_META`. Use [typed `RelationshipLinkage`](relationships-and-documents.md#typed-linkage)
to keep `meta` with a typed reference. Your application checks whether the identifiers exist and may
be linked. Neither PATCH reader uses `included`.

## Structured attributes and containers {#structured-attributes-and-containers}

JSON:API defines updates at the attribute level. An ordinary object is a whole-value replacement,
even inside `PatchPresence<Address>`. Its children follow normal Jackson conversion and validation.
Lists, sets, arrays and maps are also replacements.

A structured attribute with a directly bindable presence wrapper opts into recursive
binding. At that level the same two-state and three-state rules apply per member. For example,
in `record Details(Boolean enabled, PatchPresence<String> note)`, `{"enabled":false}` leaves
`note` omitted and `{"enabled":null}` fails. Adding the first wrapper changes the semantics of
its siblings. Recursion stops at each ordinary replacement. Keep wrappers out of replacement
contents, including container elements. Newly supported ordinary and mixed paths reject such
declarations when binding a replacement. Recursive resource-side `meta` still requires wrappers
on every nested member.

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;
import com.kazforge.jsonapi.patch.PatchPresence;
import java.util.List;

public record DetailsPatch(
    PatchPresence<String> summary,
    PatchPresence<String> language
) {}

@JsonApiResource(type = "articles")
public record StructuredArticlePatch(
    @JsonApiId String id,
    @JsonApiAttribute PatchPresence<DetailsPatch> details,
    @JsonApiAttribute PatchPresence<List<String>> tags
) {}
```

### Update a single nested member

A body with `"attributes": {"details": {"summary": "Updated summary"}}` binds a new summary and leaves
`details.language` and `tags` omitted. An empty `details` object has no nested changes. An explicit
`"details": null` supplies null for the outer attribute.

### Replace a collection attribute atomically

A body with `"attributes": {"tags": []}` replaces the tags with an empty list. There is no
element-by-element PATCH for containers; use relationships for items with their own identity or
lifecycle.

## Validate endpoint identity before binding {#validate-endpoint-identity}

When the URL identifies the resource, check the body against that identity before binding.

```java
import com.kazforge.jsonapi.core.aggregate.ValidationContext;
import com.kazforge.jsonapi.core.validation.DocumentUsage;
import com.kazforge.jsonapi.core.validation.EndpointIdentity;
import com.kazforge.jsonapi.document.DocumentReadContext;
import com.kazforge.jsonapi.document.PrimaryDataKind;

EndpointIdentity target = new EndpointIdentity("articles", "1");
ValidationContext updateValidation = ValidationContext.defaults()
    .withDocumentUsage(DocumentUsage.UPDATE_REQUEST)
    .withExpectedEndpointIdentity(target);
DocumentReadContext context = DocumentReadContext.of(
    updateValidation,
    PrimaryDataKind.RESOURCE
);

var validated = api.documents().read(body, context);
ArticlePatch checked = api.patches().bindPatch(validated, ArticlePatch.class);
```

If the body's type or ID differs, the document read fails with `ENDPOINT_IDENTITY_MISMATCH`. Pass the
route ID as a string even when your DTO uses a UUID. The comparison is exact, so different spellings
of the same UUID can fail to match. Conversion happens after the match. An ID that cannot be converted
yields `IDENTIFIER_CONVERSION_FAILED` at the resource-relative `/id`.

### Locate supplied PATCH values {#patch-source-attribution}

Use `bindPatchWithSources` instead of `bindPatch` when you need source pointers, or
`readPatchWithSources` when you do not validate the endpoint separately.

```java
import com.kazforge.jsonapi.mapping.BindingSource;
import com.kazforge.jsonapi.mapping.BoundResource;
import java.util.List;

BoundResource<ArticlePatch> boundPatch = api.patches()
    .bindPatchWithSources(validated, ArticlePatch.class);
ArticlePatch sourcedPatch = boundPatch.resource();

BindingSource clearedSubtitle = boundPatch.source(List.of("subtitle"));
BindingSource omittedTitle = boundPatch.source(List.of("title"));
```

With the second request body, the subtitle is `PRESENT_NULL` at `/data/attributes/subtitle`. The
omitted title has no pointer. Look up sources using Java property-path segments. When the binding
cannot prove a location it reports `UNRESOLVED`.

## Low-level commands {#low-level-commands}

Use `readCommand` when you need the supplied changes as data rather than a dedicated PATCH DTO. This
example uses the `ArticleView` resource from
[the relationship guide](resources.md#write-relationships-read-linkage).

```java
import com.kazforge.jsonapi.patch.PatchCommand;

PatchCommand<ArticleView> command = api.patches().readCommand(
    body,
    ArticleView.class
);
Object identity = command.identity();
```

With the first request, the command has identity `"1"` and one change for `title`. Omitted members do
not appear.

<!-- x-release-please-start-version -->
[`bindCommand`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/api/JsonApiPatches.html#bindCommand(com.kazforge.jsonapi.core.model.JsonApiDocument,java.lang.Class))
is the pre-validated counterpart to `readCommand`, binding a `JsonApiDocument` into a
`PatchCommand<T>` without re-parsing or revalidation. When an ordinary DTO contains a traversable
bean attribute or resource/relationship `meta`, the low-level command represents supplied nested
changes as a recursive
[`StructuredPatch`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/StructuredPatch.html)
while keeping containers atomic.
<!-- x-release-please-end -->

## Validation and mapping boundaries

- Both readers require one resource object with `type` and `id`; `lid` alone is not enough.
- Typed PATCH rejects unknown supplied members, wrapped IDs and malformed wrapper declarations. Low-level commands skip unknown members but still fail if a mapped value cannot be converted.
- The configured Jackson mapper controls names and conversions. A property converter can make a bean-shaped attribute atomic. Object-valued `meta` and primitive nested targets cannot accept null.

See [Diagnostics](diagnostics.md) for failure details.

<!-- x-release-please-start-version -->
See
[`JsonApiPatches`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/api/JsonApiPatches.html)
,
[`PatchPresence`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchPresence.html),
[`PatchCommand`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchCommand.html),
[`PatchChange`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchChange.html),
and
[`StructuredPatch`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/StructuredPatch.html)
for exact contracts.
<!-- x-release-please-end -->
