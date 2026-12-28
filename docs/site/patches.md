---
title: "Handle JSON:API PATCH requests in Java"
description: "Update an article title, clear a subtitle and preserve omitted fields using Java DTOs and PatchPresence."
---

# Handle JSON:API PATCH requests in Java {#patch}

An editor changes an article's title. Should the subtitle stay as it is or disappear?
With [JSON:API PATCH](https://jsonapi.org/format/1.1/#crud-updating), omitting `subtitle`
leaves it alone. Sending `"subtitle": null` asks to clear it.

## Read a PATCH request {#authoring-updates-versus-reading-partial-updates}

Use `api.patches().readPatch(...)` with the [runtime from Getting started](getting-started.md#configure-a-runtime).
If you're building a client, [write the update request](resources.md#author-an-update-document)
with `api.resources().writeUpdateDocument(...)`.

## Choose a Java type for each field {#typed-update-presence}

Use `PatchPresence<T>` to distinguish omission, explicit `null` and a supplied value. For fields that never accept an
explicit `null`, a nullable Java reference such as `Boolean`, `Integer` or `String` is enough.

### Three states with PatchPresence

For the article, wrap both fields so you can reject a request to clear the title but
allow one that clears the subtitle. Keep the ID unwrapped. Relationships and `meta`
require wrappers.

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

| Client sends | Value in `ArticlePatch` | What to do |
| --- | --- | --- |
| No member | `Omitted` | Keep the current value |
| JSON `null` | `Present(null)` | Clear the field if allowed |
| A value | `Present(value)` | Apply the supplied value |

### Three basic update requests

The article starts with the title “Working with JSON:API” and the subtitle “A practical introduction.”
This first request changes the title and leaves the subtitle alone. Use the other two request bodies
with the same binding and application code.

#### 1. Change only the title {#1-omitted-field-and-supplied-replacement}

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

#### 2. Clear the subtitle {#2-explicit-null-on-a-nullable-attribute}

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

#### 3. Replace the subtitle {#3-supplied-value-on-a-nullable-attribute}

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
`nextSubtitle` becomes `null`. With the third, it becomes the new subtitle.

### Mix ordinary fields and wrappers

For example, clients can uncheck an item by sending `false` and clear a note by sending
`null`. Here the client changes only the checkbox:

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

An omitted ordinary field becomes Java `null`. Apply supplied values even when they're
`false`, `0` or an empty list. An explicit JSON `null` or a value that converts to Java `null`
fails with `UNSUPPORTED_ATTRIBUTE_VALUE` at the attribute path.

You can use ordinary fields throughout a DTO. Give them matching read and write types,
side-effect-free accessors and constructors that preserve nulls. A default that fills in
an omitted value fails with `INVALID_PATCH_PROPERTY_TYPE`. Primitive attributes, ordinary
`Optional` fields and property-level converters are unsupported.

Annotated members do not need a readable accessor. Setter-only, creator-only and
`@JsonProperty(access = WRITE_ONLY)` members bind like any other, so a PATCH DTO can keep
sensitive input off its serialized form. A value supplied for a `READ_ONLY` member is never
applied.

If you reuse a DTO with required fields, choose validation groups that allow omitted
properties to be `null`.

### Use your own presence wrapper

If you already use a wrapper such as `Field<T>`, mark the boolean that tracks presence
with `@JsonApiPatchPresence.Flag` and the value with `@JsonApiPatchPresence.Value`.

=== "Record"

    ```java
    import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;

    @JsonApiPatchPresence
    public record Field<T>(
        @JsonApiPatchPresence.Flag boolean supplied,
        @JsonApiPatchPresence.Value T content
    ) {}
    ```

=== "Immutable class"

    ```java
    import com.fasterxml.jackson.annotation.JsonCreator;
    import com.fasterxml.jackson.annotation.JsonProperty;
    import com.kazforge.jsonapi.annotation.JsonApiPatchPresence;

    @JsonApiPatchPresence
    public final class Field<T> {
        @JsonApiPatchPresence.Flag public final boolean supplied;
        @JsonApiPatchPresence.Value public final T content;

        @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
        public Field(@JsonProperty("supplied") boolean supplied,
                     @JsonProperty("content") T content) {
            this.supplied = supplied;
            this.content = content;
        }
    }
    ```

With either definition, replace `PatchPresence<String>` with `Field<String>` in `ArticlePatch`:

```java
import com.kazforge.jsonapi.annotation.JsonApiAttribute;
import com.kazforge.jsonapi.annotation.JsonApiId;
import com.kazforge.jsonapi.annotation.JsonApiResource;

@JsonApiResource(type = "articles")
public record ArticlePatch(
    @JsonApiId String id,
    @JsonApiAttribute Field<String> title,
    @JsonApiAttribute Field<String> subtitle
) {}
```

The `readPatch` call stays the same:

```java
ArticlePatch patch = api.patches().readPatch(body, ArticlePatch.class);
```

In your update code, replace the `switch` on `PatchPresence` with a check of `supplied`
before using `content`. For the [request that clears the subtitle](#2-explicit-null-on-a-nullable-attribute),
`patch.title()` holds `Field(false, null)` and `patch.subtitle()` holds `Field(true, null)`.

<!-- x-release-please-start-version -->
For wrappers that use getters or a static factory, see
[`@JsonApiPatchPresence`](https://www.javadocs.dev/com.kazforge/jsonapi-java-annotations/1.2.0/com/kazforge/jsonapi/annotation/JsonApiPatchPresence.html).
<!-- x-release-please-end -->

For Jakarta Validation constraints on `T`, register a `ValueExtractor` for your wrapper that
emits the payload only when supplied, including explicit null.

## Relationships replace linkage {#relationships-replace-linkage}

To change who wrote the article, supply the new author's identifier in the relationship's
`data` member. Omit the relationship to keep the current author. To edit the author's name,
update the person separately. See [Updating Relationships](https://jsonapi.org/format/1.1/#crud-updating-relationships).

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

To update just the summary, put a presence wrapper on a member of the nested object.
That first directly bindable wrapper switches the whole level to per-member updates.

For example, in `record Details(Boolean enabled, PatchPresence<String> note)`,
`{"enabled":false}` leaves `note` alone. Sending `{"enabled":null}` fails because
`enabled` is an ordinary field.

Recursion stops at a value that Jackson replaces as a whole. Keep wrappers out of
replacement values, including collection elements. Ordinary and mixed DTOs reject
these wrappers when binding a replacement. Recursive resource `meta` requires a
wrapper on every nested member.

For the article, wrap `summary` and `language` separately so clients can change either one:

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

For the [request that clears the subtitle](#2-explicit-null-on-a-nullable-attribute),
`clearedSubtitle.presence()` is `PRESENT_NULL` and `clearedSubtitle.location().pointer()`
is `/data/attributes/subtitle`. The omitted title has no pointer.
Look up sources using Java property names. If the reader cannot determine the location,
it reports `UNRESOLVED`.

## Low-level commands {#low-level-commands}

Use `readCommand` to get a list of changes for an existing resource class. This example
uses `ArticleView` from [Resources](resources.md#write-relationships-read-linkage).

```java
import com.kazforge.jsonapi.patch.PatchCommand;

PatchCommand<ArticleView> command = api.patches().readCommand(
    body,
    ArticleView.class
);
Object identity = command.identity();
```

For the [title change](#1-omitted-field-and-supplied-replacement), the command identifies
article `"1"` and lists only the change to `title`.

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
[`JsonApiPatches`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/api/JsonApiPatches.html),
[`PatchPresence`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchPresence.html),
[`PatchCommand`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchCommand.html),
[`PatchChange`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/PatchChange.html),
and
[`StructuredPatch`](https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/patch/StructuredPatch.html)
for exact contracts.
<!-- x-release-please-end -->
