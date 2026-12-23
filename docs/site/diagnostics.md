---
title: "Diagnose JSON:API validation, mapping, and query errors"
description: "Find the cause of a JSON:API validation, mapping or query failure and return a useful error response."
---

# Diagnose JSON:API validation, mapping, and query errors {#diagnostics}

A client sends the title as a string where `POST /articles` expects an `attributes` object.
How can you show the client which value to fix?

Use `api` and `Article` from [Getting started](getting-started.md#read-and-write-an-article).
Here is the request body (`invalidArticleBody`):

```json
{
  "data": {
    "type": "articles",
    "attributes": "Working with JSON:API"
  }
}
```

Reading the request with `readCreate` throws [`JsonApiDocumentReadException`][read-exception]
before DTO binding begins:

```java
import com.kazforge.jsonapi.diagnostic.CodecFailureCategory;
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException;

try {
    api.resources().readCreate(invalidArticleBody, Article.class);
} catch (JsonApiDocumentReadException read) {
    CodecFailureCategory category = read.category(); // CodecFailureCategory.UNEXPECTED_TOKEN
    String pointer = read.jsonPointer();             // "/data/attributes"
}
```

The category tells you what went wrong. The pointer tells you where to look.
Here `/data/attributes` identifies the string in the request, so you can use it in the
[error response](#build-an-application-owned-error-response):

```json
{
  "errors": [
    {
      "status": "400",
      "code": "invalid-request-value",
      "title": "A request value has the wrong JSON shape",
      "source": {
        "pointer": "/data/attributes"
      }
    }
  ]
}
```

Check whether a failure came from the request, your configuration or the data you were
about to send. Returning a client error for a mistake in your response would send the
client looking for a problem they can't fix.

## What failed?

| Exception family | Stage | Machine-readable properties |
|------------------|-------|-----------------------------|
| [`JsonApiDocumentReadException`][read-exception] | JSON decoding, local core construction, or aggregate validation during a document read | `category()`, document-relative `jsonPointer()`, non-null `sourceLocation()`, nullable `ruleCode()` |
| [`JsonApiMappingException`][mapping-exception] | Resource mapping, DTO binding, registries, link decoration, include/fieldset selection, or PATCH binding | `diagnostic()`, nullable `resourceClass()`, nullable `location()`; `propertyPath()` is the location's string view |
| [`JsonApiValidationException`][validation-exception] | Direct core construction, explicit aggregate validation, or a validated write | `ruleCode()`, `jsonPointer()` |
| [`JsonApiQueryException`][query-exception] | Raw/decoded query parsing or optional query allow-list checks | `diagnostic()`, nullable decoded `parameterName()` |

Use stable codes to decide how to respond. Reserve exception messages and causes for
diagnosis and review them for sensitive data before logging.

### Reading a document

[`CodecFailureCategory`][codec-category] distinguishes decoding from validation.
For `MALFORMED_JSON`, `UNEXPECTED_TOKEN` and `DUPLICATE_MEMBER`, `ruleCode()` is `null`.
For `LOCAL_VALIDATION` and `AGGREGATE_VALIDATION`, check the [validation rule][validation-code].

For example, the [create request](resources.md#read-an-incoming-create-request) has no ID.
Reading it with `readOne` instead of `readCreate` gives `AGGREGATE_VALIDATION` and
`RESOURCE_ID_REQUIRED` at `/data/id`. That path names the **missing** member.

If `readCreate` throws `UncheckedIOException` while reading the body of `POST /articles`,
the input stream failed. This can happen even after the closing `}` of a valid document,
so don't report `MALFORMED_JSON` to the client.

### Mapping a resource

Even a valid document can fail to bind to a Java class. Look up the
[`MappingDiagnostic`][mapping-code] for the operation that failed.

| Operation | Diagnostic | Location |
| --- | --- | --- |
| Read `{"data":{"type":"people","id":"p1"}}` as `Article.class` | `RESOURCE_TYPE_MISMATCH` | `/type` on the article mapping |
| Read a valid primary ID with [`CreateIdPolicy.REJECT`](resources.md#reject-client-generated-ids) | `CLIENT_GENERATED_ID_NOT_ALLOWED` | `/id` on the resource, `/data/id` in the single-resource request |
| Write with a disallowed include or field | `DENIED_RELATIONSHIP_INCLUDE` or `DENIED_FIELDSET_FIELD` | Check the requested `include` or `fields[TYPE]` |

The ID policy runs after decoding and type checks. A null or non-string ID fails decoding,
and a wrong resource type still reports `/type`.

### Constructing or writing a document

Calling `ErrorSource.builder().pointer("invalid").build()` throws `JsonApiValidationException`
with `INVALID_JSON_POINTER`. The same exception family covers explicit checks with
`JsonApiDocumentValidator` and validation during a write.

### Parsing a query

Check the [`QueryDiagnostic`][query-code] for malformed encoding, invalid syntax or
a name rejected by the allow-list. For example, the trailing comma in
`?fields[articles]=title,` gives `INVALID_FIELDSET_SYNTAX` with `parameterName()`
equal to `"fields[articles]"`.

## Where did it fail?

### Document and construction paths

During a read, `jsonPointer()` starts at the document root (`""`). For example,
`/data/relationships/author/data/type` points to the author's type and `/included/0/type`
to the type of the first included resource.

Check the request before returning a pointer. A missing member has no value to point to.
A truncated document may leave only an enclosing path such as `/data`. During construction
or writing, a path like `/errors/source/pointer` refers to the object you're building.

### Mapping paths and JSON member names {#mapping-coordinates-and-wire-names}

For a mapping failure, `exception.propertyPath()` gives the pointer text from
[`exception.location()`][mapping-location]. Both are `null` if there's no meaningful path,
for example when a DTO lacks `@JsonApiResource`. The optional `resourceClass()` helps you
find the relevant Java class.

`readOne`, `readCreate`, `readMany` and `readPatch` report paths relative to one resource.
Jackson's `JsonApiDomainDocumentReader` uses a `ResourceTypeRegistry` to bind primary and
included resources and adds the resource's position in the document:

| Resource occurrence | Resource-relative location | Composed document location |
|---------------------|----------------------------|----------------------------|
| Single primary resource | `/attributes/headline` | `/data/attributes/headline` |
| First resource in a primary collection | `/relationships/author/data` | `/data/0/relationships/author/data` |
| Second included resource | `/attributes/title` | `/included/1/attributes/title` |

A typed reader can also report just the resource path, such as `/included/1`.
Pointers use JSON names. If Jackson exposes `title` as `headline`, look for `/attributes/headline`.

An empty pointer (`""`) means the root. A slash (`"/"`) refers to a member with an empty
name. Pass each raw name separately to `MappingLocation.of(...)` so it can escape `~` as
`~0` and `/` as `~1`. For example, a `details` object has a key named `a/b~c`:

```java
import com.kazforge.jsonapi.diagnostic.MappingLocation;

MappingLocation nested = MappingLocation.of("attributes", "details", "a/b~c");
// nested.pointer() is "/attributes/details/a~1b~0c"
```

Use document-relative locations as they are. Only prepend a path to a resource-relative
location. For a single resource, use `MappingLocation.of("data").append(relativeLocation)`.
For the third item in a collection, use `MappingLocation.of("data", "2").append(relativeLocation)`.
Check that the resulting pointer resolves in this request.

### Query parameters

For `fields%5Barticles%5D=title,`, `parameterName()` returns the decoded name
`fields[articles]`. Use it as `source.parameter`. If the name itself has malformed
percent encoding, `MALFORMED_ENCODING` leaves the name `null`. Omit the source in that case.
See [query parsing](query-and-representation.md) for examples.

### Numeric source positions

Every `JsonApiDocumentReadException` has a [`SourceLocation`][source-location]. It contains only
numbers, so you can locate a problem without recording the payload. Check `lineNumber()`,
`columnNumber()`, `charOffset()` and `byteOffset()` individually. A negative value means
that position is unavailable.

`isKnown()` means at least one position is available. `SourceLocation.UNKNOWN` has none.
Jackson's precision depends on the input and failure. Use these positions for debugging.
JSON:API error sources use pointers or parameter names for the cases shown here.

## Build an error response {#build-an-application-owned-error-response}

A [JSON:API error pointer][error-spec] must identify an **existing request value**.
[`ErrorSource`][error-source] checks RFC 6901 syntax only. For a missing ID, point to
`/data` if that object caused the failure and exists. Otherwise omit the source.
For malformed JSON, you may have no complete value to point to.

This helper handles two request errors. Call it for request decoding or query parsing
failures only. Pass `Optional.of("/data/attributes")` after verifying the value in the
opening example. Pass `Optional.empty()` if you cannot verify a pointer.

```java
import com.kazforge.jsonapi.core.model.ErrorObject;
import com.kazforge.jsonapi.core.model.ErrorSource;
import com.kazforge.jsonapi.diagnostic.CodecFailureCategory;
import com.kazforge.jsonapi.diagnostic.JsonApiDocumentReadException;
import com.kazforge.jsonapi.query.JsonApiQueryException;
import com.kazforge.jsonapi.query.QueryDiagnostic;
import java.util.Optional;

static Optional<ErrorObject> requestError(
    RuntimeException failure, Optional<String> verifiedRequestPointer) {
    if (failure instanceof JsonApiDocumentReadException read
            && read.category() == CodecFailureCategory.UNEXPECTED_TOKEN
            && verifiedRequestPointer.filter(read.jsonPointer()::equals).isPresent()) {
        ErrorSource source = ErrorSource.builder().pointer(read.jsonPointer()).build();
        return Optional.of(ErrorObject.builder()
            .status("400")
            .code("invalid-request-value")
            .title("A request value has the wrong JSON shape")
            .source(source)
            .build());
    }
    if (failure instanceof JsonApiQueryException query
            && query.diagnostic() == QueryDiagnostic.INVALID_FIELDSET_SYNTAX) {
        String parameter = query.parameterName();
        return Optional.of(ErrorObject.builder()
            .status("400")
            .code("invalid-field-selection")
            .title("The field selection is invalid")
            .source(parameter == null ? null : ErrorSource.ofParameter(parameter))
            .build());
    }
    return Optional.empty(); // Not handled by this policy; not a successful request.
}
```

For the opening request, `requestError(read, Optional.of("/data/attributes"))` returns
an [`ErrorObject`][error-object] with status `400`. Wrap it in `JsonApiDocument.withError(...)`
and [write the error document](relationships-and-documents.md#error-documents) to produce
the response shown above.

For an invalid fieldset the helper adds the parameter name when available. It returns
`Optional.empty()` for an unverified document pointer or an unhandled failure. Let your
usual error handler deal with those cases.

<!-- x-release-please-start-version -->
[read-exception]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/JsonApiDocumentReadException.html
[mapping-exception]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/JsonApiMappingException.html
[validation-exception]: https://www.javadocs.dev/com.kazforge/jsonapi-java-core/1.2.0/com/kazforge/jsonapi/core/validation/JsonApiValidationException.html
[query-exception]: https://www.javadocs.dev/com.kazforge/jsonapi-java-query/1.2.0/com/kazforge/jsonapi/query/JsonApiQueryException.html
[codec-category]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/CodecFailureCategory.html
[validation-code]: https://www.javadocs.dev/com.kazforge/jsonapi-java-core/1.2.0/com/kazforge/jsonapi/core/validation/ValidationRuleCode.html
[mapping-code]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/MappingDiagnostic.html
[query-code]: https://www.javadocs.dev/com.kazforge/jsonapi-java-query/1.2.0/com/kazforge/jsonapi/query/QueryDiagnostic.html
[mapping-location]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/MappingLocation.html
[source-location]: https://www.javadocs.dev/com.kazforge/jsonapi-java-api/1.2.0/com/kazforge/jsonapi/diagnostic/SourceLocation.html
[error-source]: https://www.javadocs.dev/com.kazforge/jsonapi-java-core/1.2.0/com/kazforge/jsonapi/core/model/ErrorSource.html
[error-object]: https://www.javadocs.dev/com.kazforge/jsonapi-java-core/1.2.0/com/kazforge/jsonapi/core/model/ErrorObject.html
<!-- x-release-please-end -->
[error-spec]: https://jsonapi.org/format/1.1/#error-objects
