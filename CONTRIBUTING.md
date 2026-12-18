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

## Review snapshots

Use **Publish review snapshots** in Actions on a protected branch of this repository.
Review the complete commit first. Select that branch and paste its full SHA into
`commit`. The job checks out the matching dispatch SHA, runs the build with
strict dependency verification, then uses the existing Central Portal user token
only for Gradle's snapshot publication step. Enable snapshots for `com.kazforge`
in the [Portal](https://central.sonatype.org/publish/publish-portal-snapshots/)
before the first authorized upload. These artifacts are public, replaceable and
temporary. Record the full commit and use a fresh coordinate for every revision.

For a local rehearsal from a clean checkout with JDK 21, run

```sh
./gradlew --dependency-verification=strict -PsnapshotCommit="$(git rev-parse HEAD)" -PuploadSnapshots=false publishAllPublicationsToCentralSnapshotsRepository
```

This writes `com.kazforge` publications at `0.0.0-<full-sha>-SNAPSHOT` under
`build/snapshots/`. The POM SCM tag records the commit. Release builds keep
the checked-in version and the signed staging path. Stable publication rejects
snapshot references in Maven and Gradle metadata. The publish log includes
SHA-256 checksums for primary JARs, POMs and Gradle module metadata.
