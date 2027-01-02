# ADR-008: JSpecify Nullness

**Status:** Accepted  
**Date:** 2026-07-29

## Context

The document model uses Java `null` for member absence while sealed types represent explicit JSON `null` ([ADR-002](002-document-representation.md)). That contract lived mainly in Javadoc and runtime checks (`LocalValidation.requireNonNull`). Public APIs need a standard, tool-checkable way to declare which reference types may be null without adding a functional runtime dependency to `jsonapi-java-core`.

Competing annotation sets (JSR-305, JetBrains, Checker Framework) fragment tooling. JSpecify is the cross-tool nullness vocabulary.

## Decision

- Use only `org.jspecify.annotations` (`@NullMarked`, `@Nullable`). Do not add `@NonNull` under `@NullMarked` scopes.
- Mark every production package with `@NullMarked` on `package-info.java`.
- Annotate Java type usages that may be null with `@Nullable`. This covers member absence on containing objects and intentionally null map/list values.
- Keep sealed wire-null variants (`DocumentData.NullData`, relationship linkage null variants, and similar). Do not represent explicit JSON `null` as a bare `@Nullable` reference where a sealed type already exists.
- Keep runtime construction checks; annotations document contracts, they do not replace them.
- Depend on `org.jspecify:jspecify` as **`compileOnly`** in the shared library convention plugin so published core artifacts remain free of third-party runtime dependencies. Nullness annotations still appear in the compiled classes.
- Enforce nullness on Java production sources with Error Prone and NullAway in JSpecify mode.
  Require explicit null marking for production code. Groovy/Spock test sources need no annotations.

## Consequences

- Callers and IDEs can distinguish absence-nullable members from non-null payloads.
- NullAway fails `./gradlew clean build` when annotated contracts are violated in main sources.
- New production packages must ship `@NullMarked` package-info and follow this policy.
