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

## Dependency verification

Keep checksum verification enabled. For dependency updates, include any required changes to
[`gradle/verification-metadata.xml`](gradle/verification-metadata.xml).
