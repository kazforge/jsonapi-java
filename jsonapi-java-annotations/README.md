# jsonapi-java-annotations

<!-- x-release-please-start-version -->
Use these annotations to map Java classes and records to JSON:API resources. Start with the
[resource DTO examples](https://jsonapi.kazforge.com/core/1.3.1/resources/).
<!-- x-release-please-end -->

The [annotation package](src/main/java/com/kazforge/jsonapi/annotation/package-info.java) explains
where to declare the annotations and how the adapter finds annotated properties. The module has
no runtime dependencies and can be used on DTOs independently of Jackson.

For typed PATCH requests, see the
[custom presence wrapper examples](../docs/site/patches.md#use-your-own-presence-wrapper)
and the [marker contract](src/main/java/com/kazforge/jsonapi/annotation/JsonApiPatchPresence.java).
