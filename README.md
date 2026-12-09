# jsonapi-java

Read, write, and validate [JSON:API 1.1](https://jsonapi.org/format/1.1/) documents in Java 21 or later. Map application DTOs with Jackson 3 and distinguish omitted fields from explicit null in PATCH requests. For Spring MVC, use the [Spring companion](https://github.com/kazforge/jsonapi-java-spring).

## Get started

Add `com.kazforge:jsonapi-java-jackson3` from Maven Central. Packages use `com.kazforge.jsonapi.*`.

<!-- x-release-please-start-version -->
[Install Core and run the first example](https://jsonapi.kazforge.com/core/1.0.0/getting-started/)
· [API reference](https://jsonapi.kazforge.com/core/1.0.0/getting-started/#api-reference-and-next-steps)
<!-- x-release-please-end -->

[Documentation portal](https://jsonapi.kazforge.com/core/)

Starting with 1.0, breaking changes to the documented public API require a major release.

## Modules

The five modules share one version.

| Module | Purpose |
|--------|---------|
| [`jsonapi-java-core`](jsonapi-java-core/README.md) | Dependency-free document model and validation |
| [`jsonapi-java-annotations`](jsonapi-java-annotations/README.md) | Domain-mapping role annotations |
| [`jsonapi-java-api`](jsonapi-java-api/README.md) | Neutral application and capability contracts |
| [`jsonapi-java-query`](jsonapi-java-query/README.md) | Neutral query-parameter parsing |
| [`jsonapi-java-jackson3`](jsonapi-java-jackson3/README.md) | Native Jackson 3 runtime |

## Contribute

[Build and contribute](CONTRIBUTING.md) · [Report a vulnerability](SECURITY.md) · [Maintainer docs](docs/README.md)

## License

[Apache License 2.0](LICENSE).
