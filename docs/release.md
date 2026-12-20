# Release lifecycle

This page owns release mechanics. Version and change semantics are defined in
[ADR-014](adr/014-unified-release-train.md).

## Release flow

The [Release workflow](../.github/workflows/release.yml) handles pushes to `main` and
published GitHub Releases.

1. release-please maintains a rolling release PR with the root version, changelog,
   manifest, public guide dependency examples, and homepage current-release line.
2. Merging that PR creates the `v<version>` tag and GitHub Release.
3. When `kazforge-release[bot]` publishes a stable GitHub Release, a separate run tests
   the tagged commit with the full Java and Jackson matrices. Once CI passes, the publish job
   checks the tag, commit and project version. It builds and signs
   Maven publications, generates SBOMs and provenance attestations, and uploads the bundle
   to Central for automatic publishing.
4. After a successful upload, `docs-publish` calls the shared documentation workflow
   to package `docs/site/` from the software tag as the immutable `docs-site.tar.gz` release asset
   and notify `jsonapi-docs` for assembly, validation, and deployment.

`gradle.properties` is the version source. Keep the release-managed markers in
`docs/site/getting-started.md` and `docs/site/index.md`; do not update their release versions
independently. These versions advance when the release PR merges, before Central publication is
verified; the homepage current-release line is not confirmation of artifact availability.

For an intentional version jump, add `Release-As: <version>` to the body of the squash commit
on `main`. This requests a release PR; it does not publish artifacts. Review and merge the
resulting release PR separately.

## Release PR review

Release notes must reflect meaningful consumer-visible changes. Keep the PR open
as an accumulator; do not merge it for internal-only changes. Merging is the release decision.

Before merging:

- Check that the version, manifest, changelog, guide dependency examples, and homepage current-release
  line agree.
- Review [supported API and behavior changes](architecture.md#public-api-ownership),
  including dependency support changes, against ADR-014 and the release notes.
- For Jackson baseline changes, check the documented
  [Jackson 3](../jsonapi-java-jackson3/README.md#jackson-support) support and run the checks below.
- Check the five-artifact inventory against [ADR-016](adr/016-jackson-3-only-product-scope.md).
  The retired Jackson 2 and standalone mapping artifacts must not reappear in the bundle.
- Check every public guide Javadoc/class link and source fallback against the **proposed release version**, not the previously published version. Versioned docs must be tag-ready before merging the release PR; check relative links and assets under `/core/<version>/` and leave portal publication to the portal owner.
- Confirm required PR checks pass.

## Publication verification

Check that the publish job succeeded and all release-train artifacts are available
on Maven Central under `com.kazforge` before announcing availability. Verify signed
publications, per-module `cyclonedx` SBOMs, and GitHub provenance/SBOM attestations for
the primary JARs. Published artifacts are immutable; corrections require a new train version.

After publication, verify that the already-versioned links in the tagged guide resolve for all five
consumer artifacts and that the shared portal publishes the release guide. If javadocs.dev is
unavailable, link to source Javadocs pinned to the same tag and label them as source.

The [documentation revision workflow](../.github/workflows/docs-revisions.yml) calls the same shared
publisher for changes confined to `docs/site/` on `main`. It appends `docs-site-r<N>.tar.gz` assets
to the current software release, preserving the original snapshot and earlier revisions. Keep
revisions compatible with that released API. The portal selects the highest numeric revision
without changing software versions or guide URLs. Do not amend released tags or replace assets.

Portal-root discovery files are maintained by `jsonapi-docs`, not Core.

## Dependency-baseline acceptance

When changing a Jackson minimum or test-version selection, test both selections:

```bash
./gradlew clean build
./gradlew :jsonapi-java-jackson3:test -PjacksonTestVersion=current
```

Generate consumer metadata for Jackson 3:

```bash
./gradlew :jsonapi-java-jackson3:generatePomFileForMavenJavaPublication \
  :jsonapi-java-jackson3:generateMetadataFileForMavenJavaPublication
```

Repeat with `-PjacksonTestVersion=current`. Compare Jackson 3's
`build/publications/mavenJava/pom-default.xml` and `module.json` using `xmllint` and `jq`.
Both selections must publish the documented Jackson minimums with ordinary version declarations:
no strict constraints, forced versions, platforms, or version ranges.

## Failure and retry

- Conflicting release PR: resolve in favor of the release-please proposal and re-review the version.
- If Release Please failed before creating the tag or release, retry that job.

For an existing tag, open the `Release` run triggered by the published GitHub Release.
Check its upload log, the Central Portal and the version's coordinates on Maven Central.
If you confirm nothing reached Central, fix the cause and choose **Re-run failed jobs**
on that run. Leave the tag in place.

Never repeat an upload that's pending, published or uncertain. Wait for pending deployments
and resolve any uncertainty with Sonatype. If only docs failed, retry just that job.
If Central rejects the bundle, fix the validation errors and ship a new train version.
