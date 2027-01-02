# Vision

`jsonapi-java` makes JSON:API 1.1 documents straightforward to read, write, and validate in Java.
Applications can use the document model directly or opt into DTO mapping and query parsing.
Framework integration belongs in companion libraries that build on the released public API.

## Product boundary

The library handles document structure, validation, and conversion. Applications decide which
endpoints, fields, includes, profiles, and extensions to offer. They also own authorization,
business rules, query execution, relationship resolution, and persistence. A PATCH projection
represents requested changes. The application decides which changes to apply and how to save them.

## Design principles

- Preserve distinctions clients can see on the wire, including omitted members, explicit `null`,
  empty values, and relationship cardinality.
- Keep the document model usable without a JSON backend. Keep DTO mapping opt-in without requiring
  inheritance or framework interfaces.
- Follow the caller's Jackson configuration for Java properties and use JSON:API annotations only
  to assign their roles. Validate the document before binding application values.
- Keep relationship linkage explicit. Automatically building an object graph would require the
  library to make decisions about identity, loading, and authorization.
- Preserve valid extension and `@` members. Add extension-specific behavior only when the project
  explicitly takes on that feature.

See [architecture](architecture.md) for how the modules work together and
[conformance](conformance.md) for what each layer supports. An application's JSON:API compliance
also depends on the decisions it makes at the HTTP and application layers.
