# Changelog

Consumer-visible changes for the unified release train shared by the
`com.kazforge:jsonapi-java-*` artifacts. Version and change semantics follow
[ADR-014](docs/adr/014-unified-release-train.md); release-please maintains future
entries. Tags are named `v<version>`.

## [1.3.1](https://github.com/kazforge/jsonapi-java/compare/v1.3.0...v1.3.1) (2027-01-01)

### Bug Fixes

* Reject supplied read-only PATCH relationships and metadata instead of silently ignoring them ([150107d](https://github.com/kazforge/jsonapi-java/commit/150107d299be4f2f1ab70190fb612d96168c45a9)).
* Distinguish invalid PATCH DTO declarations (`NON_DESERIALIZABLE_PATCH_DECLARATION`) from rejected client input (`NON_DESERIALIZABLE_PROPERTY`), enabling more precise error handling.

### Performance Improvements

* Validate include paths in linear time ([9c3d109](https://github.com/kazforge/jsonapi-java/commit/9c3d1092eea9ccc83f4d7ccbd4b78f8909ca4dcc)).
* Reduce allocation overhead across resource mapping and redundant work in PATCH binding. In a JMH benchmark with 1,000 resources, read allocations decreased by approximately 22%, write allocations by 26%, and write time by 25% compared to 1.3.0.

## [1.3.0](https://github.com/kazforge/jsonapi-java/compare/v1.2.0...v1.3.0) (2026-12-28)


### Features

* **api:** support context-aware document writes ([2b5734f](https://github.com/kazforge/jsonapi-java/commit/2b5734f7f4810853059cae56fdef894c28c0dd85))
* **jackson3:** expose identifier metadata in resource descriptions ([f2b025c](https://github.com/kazforge/jsonapi-java/commit/f2b025c2bf8e947f3c82fff9d8cbec686905d499))
* **jackson3:** support input-only members in typed PATCH DTOs ([320213e](https://github.com/kazforge/jsonapi-java/commit/320213ed65158c563e5c89dfccab2ce91416230d))


### Bug Fixes

* **jackson3:** describe direct resource relationships on writes ([8582810](https://github.com/kazforge/jsonapi-java/commit/85828109c32749edafed199674d49e13d083ce1e))
* **jackson3:** reject supplied read-only PATCH attributes ([7f0cdc5](https://github.com/kazforge/jsonapi-java/commit/7f0cdc5f1408bb064339119cc9d73a3557fe5f45))
* **jackson3:** report stream I/O failures consistently on reads and writes ([6b6d876](https://github.com/kazforge/jsonapi-java/commit/6b6d876603a2776aa04002991b117c72883d758f))

### Migration notes

* Stream I/O failures now throw `UncheckedIOException` on both reads and writes. If you catch `JacksonException` for output I/O failures, catch `UncheckedIOException` instead.
* Typed PATCH now rejects supplied read-only attributes with `NON_DESERIALIZABLE_PROPERTY`, even when the value is `null`. Previously, plain attributes could report `INVALID_PATCH_PROPERTY_TYPE` and wrapped attributes could be ignored. Omission remains valid.

## [1.2.0](https://github.com/kazforge/jsonapi-java/compare/v1.1.0...v1.2.0) (2026-12-20)


### Features

* **api:** expose the JSON:API media type as a string constant ([c2aefa3](https://github.com/kazforge/jsonapi-java/commit/c2aefa3e0660d281268acf9a36b4a6392eb2ba1d))
* **jackson3:** describe resolved resource mappings ([8f91cc4](https://github.com/kazforge/jsonapi-java/commit/8f91cc4f29361f3a4c24c8f8ae44e2edec7f9e04))

## [1.1.0](https://github.com/kazforge/jsonapi-java/compare/v1.0.0...v1.1.0) (2026-12-12)


### Features

* **patch:** bind ordinary and mixed resource attributes ([fad949f](https://github.com/kazforge/jsonapi-java/commit/fad949f7d35ac59f722828f6f75b98f89d040c87))
* **patch:** support application-defined presence wrappers ([ad78f2c](https://github.com/kazforge/jsonapi-java/commit/ad78f2c85971d5435ed40f913335722103f890c3))

## [1.0.0](https://github.com/kazforge/jsonapi-java/compare/v0.10.0...v1.0.0) (2026-12-08)


### Miscellaneous Chores

* **release:** prepare Core 1.0.0 ([318db08](https://github.com/kazforge/jsonapi-java/commit/318db08550f5f7c2014354aea8f4d646c8b1334c))

## [0.10.0](https://github.com/kazforge/jsonapi-java/compare/v0.9.0...v0.10.0) (2026-12-05)


### Features

* **mapping:** support representation validation before mutation ([442c143](https://github.com/kazforge/jsonapi-java/commit/442c143dc2f37d6236b1b33d8883cb2042de5c31))

## [0.9.0](https://github.com/kazforge/jsonapi-java/compare/v0.8.0...v0.9.0) (2026-12-03)


### Features

* **mapping:** support typed resource references ([d97972a](https://github.com/kazforge/jsonapi-java/commit/d97972aa4d477ff76051a502cde3faebf54e23e3))

## [0.8.0](https://github.com/kazforge/jsonapi-java/compare/v0.7.0...v0.8.0) (2026-12-01)


### Features

* **mapping:** support identifier-free create DTOs ([9d21956](https://github.com/kazforge/jsonapi-java/commit/9d219560db04ea0cc9cb8bfdd801c5dd8bf6ac9b))

## [0.7.0](https://github.com/kazforge/jsonapi-java/compare/v0.6.0...v0.7.0) (2026-11-30)


### Features

* **mapping:** support create id policy ([b28a15b](https://github.com/kazforge/jsonapi-java/commit/b28a15b4fa8c67a24d301f5a15aefbf27a52ddde))

## [0.6.0](https://github.com/kazforge/jsonapi-java/compare/v0.5.1...v0.6.0) (2026-11-27)


### Features

* **api:** support typed nullable single-resource writes ([46e2f4c](https://github.com/kazforge/jsonapi-java/commit/46e2f4cdddabe1b374340f03ea4503da271a5b7e))

## [0.5.1](https://github.com/kazforge/jsonapi-java/compare/v0.5.0...v0.5.1) (2026-11-24)


### Bug Fixes

* **codec:** reject resource-only members on relationship primary identifiers ([d8977b4](https://github.com/kazforge/jsonapi-java/commit/d8977b47c15c6f1fe49df942cb0a89e7719f7d05))

## [0.5.0](https://github.com/kazforge/jsonapi-java/compare/v0.4.0...v0.5.0) (2026-11-20)


### Features

* **mapping:** add source attribution to create and typed patch binding ([914601b](https://github.com/kazforge/jsonapi-java/commit/914601bd5935d5ea9c5e393594847896c9c606f2))


## [0.4.0](https://github.com/kazforge/jsonapi-java/compare/v0.3.0...v0.4.0) (2026-10-16)


### Features

* **api:** add create-aware resource DTO reads ([08bdd83](https://github.com/kazforge/jsonapi-java/commit/08bdd83e49a383b2c6cac45372dcbf13edbc3870))

## [0.3.0](https://github.com/kazforge/jsonapi-java/compare/v0.2.0...v0.3.0) (2026-10-15)


### ⚠ BREAKING CHANGES

* **jackson:** consolidate internal mapping into jackson 3
* **jackson:** the Jackson 2 adapter is no longer published; use jsonapi-java-jackson3.

### Features

* **core:** add focused record construction helpers ([9bd42cd](https://github.com/kazforge/jsonapi-java/commit/9bd42cdaede3823adf19b35c56df19668d486ddd))
* **jackson:** drop jackson 2 runtime support ([c7047f3](https://github.com/kazforge/jsonapi-java/commit/c7047f34cc9c6eb2ca9705dd2fa066d7995bcb6d))


### Bug Fixes

* **jackson3:** align typed patch creator-failure classification across majors ([fb300d1](https://github.com/kazforge/jsonapi-java/commit/fb300d1e70f6184c19a85e22baed72760ed2e9bc))


### Code Refactoring

* **jackson:** consolidate internal mapping into jackson 3 ([d1a14a7](https://github.com/kazforge/jsonapi-java/commit/d1a14a7d8e3efd32cfc1e0e0475e0ba177b54eaa))

## [0.2.0](https://github.com/kazforge/jsonapi-java/releases/tag/v0.2.0) (2026-10-08)

First public release of jsonapi-java, a JSON:API 1.1 library for Java 21+.
This pre-1.0 release is intended for real use; the public API may evolve before
1.0. Minor releases may break compatibility; patch releases do not.

No migration from an earlier public coordinate is required: no earlier version
of these artifacts was publicly released. Pre-public package and artifact
renames are not consumer breaking changes.

### Highlights

* Native Jackson 2 and Jackson 3 runtimes for reading and writing JSON:API documents.
* Document validation, application DTO mapping, relationships, and compound documents.
* Presence-aware PATCH binding that distinguishes absent members, explicit null, and empty values.
* Sparse fieldsets and neutral query-parameter parsing.
* One release train under `com.kazforge`, with Java packages under `com.kazforge.jsonapi`.

Endpoints, persistence, authorization, query execution, and applying updates
remain application responsibilities. Spring integration is not included.

See the [user guide](https://jsonapi.kazforge.com/) for installation and usage.
