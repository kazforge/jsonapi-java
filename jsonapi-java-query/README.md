# jsonapi-java-query

<!-- x-release-please-start-version -->
Parse JSON:API query parameters without a dependency on an HTTP framework or Jackson. See
[Query and representation](https://jsonapi.kazforge.com/core/1.3.1/query-and-representation/)
for examples of parsing a request and using the result.
<!-- x-release-please-end -->

## Choose a parser method

- Use `parseDecoded(parameters)` when your framework already gives you decoded names and
  their value lists. Pass the lists through so the parser can see repeated parameters.
- Use `parseRaw(queryString)` when you have the original query-string portion of the request URL.

See the [parser Javadoc](src/main/java/com/kazforge/jsonapi/query/JsonApiQueryParser.java) for
the input rules and overloads, and the
[package overview](src/main/java/com/kazforge/jsonapi/query/package-info.java) for how parsing
fits into an application.

See the [architecture overview](../docs/architecture.md),
[conformance checklist](../docs/conformance.md), and
[ADR-007](../docs/adr/007-module-boundaries.md).
