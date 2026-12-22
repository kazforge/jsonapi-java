---
title: "JSON:API 1.1 for Java 21+"
description: "Read and write JSON:API 1.1 in Java 21+ with Jackson 3. Map DTOs, validate documents, preserve PATCH presence, and parse queries."
---

# JSON:API 1.1 for Java 21+ {#jsonapi-java}

`jsonapi-java` reads and writes [JSON:API 1.1](https://jsonapi.org/format/1.1/) documents
with Jackson 3. You can map resources to Java records or ordinary classes. The library
validates documents on both reads and writes.

[Write an article and read it back](getting-started.md) with `com.kazforge:jsonapi-java-jackson3`.
Then [add an author](resources.md) and [serve the relationship](relationships-and-documents.md)
on its own.

Using Spring MVC? The [Spring guide](https://jsonapi.kazforge.com/spring/latest/getting-started/)
starts with a controller for the same example.

## Choose a task

| I want to… | Guide |
| --- | --- |
| Run a Java example with Gradle or Maven | [Getting started](getting-started.md) |
| Create an article, add an author or return a collection | [Resources](resources.md) |
| Serve a relationship or return an error document | [Relationships and documents](relationships-and-documents.md) |
| Tell whether a client cleared a field or left it alone | [PATCH](patches.md) |
| Return only the fields and related resources a client requested | [Query and representation](query-and-representation.md) |
| Change how Jackson maps names, IDs and relationships | [Configuration](configuration.md) |
| Find the request value that caused an error | [Diagnostics](diagnostics.md) |
| Look up a method or annotation | [API Reference](api-reference.md) |

## Who loads the author? {#application-boundaries}

For `GET /articles/1?include=author`, the [query parser](query-and-representation.md#parse-a-request)
identifies `author` as the requested relationship. Your application checks access and loads
the author. If the [representation policy](configuration.md#representation-policy) allows
`include=author`, `writeOne` puts the article in `data` and the [author in `included`](query-and-representation.md#include-a-related-resource).

## Release status

<!-- x-release-please-start-version -->

Current release: **[1.2.0][current-release]**.

[current-release]: https://github.com/kazforge/jsonapi-java/releases/tag/v1.2.0

<!-- x-release-please-end -->

Find published artifacts on [Maven Central](https://central.sonatype.com/namespace/com.kazforge).
Check the [Java and Jackson requirements](getting-started.md#compatibility).

## Project

[Releases and release notes](https://github.com/kazforge/jsonapi-java/releases) ·
[Issues](https://github.com/kazforge/jsonapi-java/issues) ·
[Apache-2.0 license](https://github.com/kazforge/jsonapi-java/blob/main/LICENSE) ·
[Security reporting](https://github.com/kazforge/jsonapi-java/blob/main/SECURITY.md) ·
[Contributing](https://github.com/kazforge/jsonapi-java/blob/main/CONTRIBUTING.md)
