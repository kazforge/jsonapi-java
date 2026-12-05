# Contributing

## Set up

Install Git and JDK 21, fork the repo, and create a branch. Use the Gradle wrapper; you do not need to install Gradle separately.

## Check your change

For source or build changes, run:

```bash
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew clean build
```

For Markdown-only changes, check the rendered headings, links, and examples. All applicable CI checks must pass. See [repository checks](docs/architecture.md#enforcement).

## Open a pull request

Target `main`. Keep the change focused, add tests where they matter, and say what you checked. Use [Conventional Commits](docs/adr/014-unified-release-train.md#conventional-commits--version-bumps) for PR titles and commit messages.

Use `fix` for Renovate vulnerability-alert updates so they trigger a patch release and appear in the release notes.

## Dependency verification

Keep checksum verification enabled. For dependency updates, include any required changes to
[`gradle/verification-metadata.xml`](gradle/verification-metadata.xml). When new checksums are needed,
run both commands to cover the default build and the current Jackson version:

```bash
./gradlew --refresh-dependencies --write-verification-metadata sha256 clean spotlessCheck build cyclonedxBom
./gradlew --write-verification-metadata sha256 :jsonapi-java-jackson3:test -PjacksonTestVersion=current
```

Gradle updates the existing file in place. If you regenerate it from scratch to remove stale entries,
save and restore the entries these commands do not generate:

- The `*-sources.jar` and `*-javadoc.jar` trust rules and the manual checksums used by IntelliJ
  for the Gradle source ZIP and bundled Groovy DSL metadata.
- The `github-dependency-graph-gradle-plugin` checksums. The [dependency graph job](.github/workflows/dependency-graph.yml)
  supplies this plugin at runtime.

Review the metadata diff, update manual checksums if their versions changed, and verify removals
with a fresh Gradle cache.
