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

Target `main`. Keep the change focused, add tests where they matter, and say what you checked. Use [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/#specification) for PR titles and commit messages.

Use `fix` for Renovate vulnerability-alert updates so they trigger a patch release and appear in the release notes.

## Dependency verification

For dependency or wrapper updates, run the same refresh as Renovate:

```bash
sh gradle/refresh-verification-metadata.sh
```

The refresh updates [`gradle/verification-metadata.xml`](gradle/verification-metadata.xml)
in place for the default and current Jackson graphs, including IDE sources and Javadoc.
It pins the Gradle source ZIP using Gradle's published checksum. Review new checksums
against publisher evidence when available and investigate any alternate checksum.
Preserve the IntelliJ Groovy DSL metadata and the
[dependency graph job](.github/workflows/dependency-graph.yml) plugin checksums.
