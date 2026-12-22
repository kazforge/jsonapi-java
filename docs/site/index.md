---
title: "JSON:API 1.1 for Java 21+"
description: "Read and write JSON:API 1.1 in Java 21+ with Jackson 3. Map DTOs, validate documents, preserve PATCH presence, and parse queries."
---

# JSON:API 1.1 for Java 21+ {#jsonapi-java}

`jsonapi-java` maps a [JSON:API 1.1](https://jsonapi.org/format/1.1/) request to a Java
record and writes the response with Jackson 3. Core validates each document as it reads or
writes it. You decide who can edit your data and how to save it.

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

## What Core does with a request {#application-boundaries}

For example, a client asks for `GET /articles/1?include=author`. The optional
[query parser](query-and-representation.md) extracts `author`. Your application checks access
and loads the article and its author. Core then writes the article in `data` and the author
in `included` if your [policy](configuration.md#representation-policy) allows it.

You can use Core with any HTTP or persistence framework. Your application handles media types,
executes queries and applies updates. The optional Spring integration has its own release cycle.

## Release status

<!-- x-release-please-start-version -->

Current release: **[1.2.0][current-release]**.

[current-release]: https://github.com/kazforge/jsonapi-java/releases/tag/v1.2.0

<!-- x-release-please-end -->

Find published artifacts on [Maven Central](https://central.sonatype.com/namespace/com.kazforge).
See the [compatibility policy](getting-started.md#compatibility).

## Project

[Releases and release notes](https://github.com/kazforge/jsonapi-java/releases) ·
[Issues](https://github.com/kazforge/jsonapi-java/issues) ·
[Apache-2.0 license](https://github.com/kazforge/jsonapi-java/blob/main/LICENSE) ·
[Security reporting](https://github.com/kazforge/jsonapi-java/blob/main/SECURITY.md) ·
[Contributing](https://github.com/kazforge/jsonapi-java/blob/main/CONTRIBUTING.md)

Maven Central publications are signed and include per-module CycloneDX SBOMs.
