# jsonapi-java-api

<!-- x-release-please-start-version -->
This module defines the Java application API implemented by the configured Jackson 3 runtime.
See the [public guide](https://jsonapi.kazforge.com/core/1.3.1/getting-started/) for setup and usage.
<!-- x-release-please-end -->

## Packages and entry points

| Package | Responsibility |
|---------|----------------|
| [`com.kazforge.jsonapi`](src/main/java/com/kazforge/jsonapi/package-info.java) | Supported-package overview and cross-package invariants |
| [`com.kazforge.jsonapi.api`](src/main/java/com/kazforge/jsonapi/api/package-info.java) | [`JsonApi`](src/main/java/com/kazforge/jsonapi/api/JsonApi.java) entry point |
| [`com.kazforge.jsonapi.document`](src/main/java/com/kazforge/jsonapi/document/package-info.java) | Document read contexts, primary-data kind, and write envelope |
| [`com.kazforge.jsonapi.mapping`](src/main/java/com/kazforge/jsonapi/mapping/package-info.java) | Resource mapping, decoration, and input source lookup |
| [`com.kazforge.jsonapi.patch`](src/main/java/com/kazforge/jsonapi/patch/package-info.java) | Presence, command, change, and structured PATCH contracts |
| [`com.kazforge.jsonapi.representation`](src/main/java/com/kazforge/jsonapi/representation/package-info.java) | Include/fieldset selection and application policy |
| [`com.kazforge.jsonapi.diagnostic`](src/main/java/com/kazforge/jsonapi/diagnostic/package-info.java) | Stable codec/mapping diagnostics and locations |

For the division between the application API and advanced adapter operations, see
[ADR-012](../docs/adr/012-level-one-application-api-contract.md). For module dependencies and
public API boundaries, see the [architecture overview](../docs/architecture.md) and
[ADR-016](../docs/adr/016-jackson-3-only-product-scope.md). See the
[conformance checklist](../docs/conformance.md) for supported JSON:API features.
