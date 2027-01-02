# Release lifecycle

[ADR-014](adr/014-unified-release-train.md) defines version bumps and compatibility policy.

## Release flow

1. On pushes to `main`, the [Release workflow](../.github/workflows/release.yml) runs release-please.
   It maintains a release PR with the next version in `gradle.properties`, the manifest, the
   changelog, and the files listed in the [release-please config](../release-please-config.json).
2. Merge the reviewed release PR to approve the release. The resulting push lets release-please
   create the `v<version>` tag and publish the GitHub Release.
3. A stable GitHub Release published by `kazforge-release[bot]` starts a separate run. It tests the
   tagged commit on Java 21 and 25 with the minimum and current Jackson versions. The publish job
   verifies the tag, commit, and project version, then builds and signs the Maven publications,
   generates SBOMs and attestations, and submits the bundle to Central for automatic publishing.
4. Once Central accepts the upload, `docs-publish` packages `docs/site/` from the tag as
   `docs-site.tar.gz` and notifies `jsonapi-docs` to build and deploy the guide. Central may still
   be validating the bundle at this point.

Keep the release-managed markers in the configured files and let release-please update the
versions. The homepage current-release line advances when the release PR merges. Confirm artifact
availability separately before announcing the release.

For an intentional version jump, add `Release-As: <version>` to the body of the squash commit
on `main`. Review and merge the resulting release PR through the usual process.

## Release PR review

Keep the release PR open until there are meaningful consumer-facing changes to ship. Use this
checklist before merging.

- Check that the project version, manifest, changelog, and release-managed README and guide
  references agree.
- Check that the release notes cover [public API and behavior changes](architecture.md#public-api-ownership),
  including changes to supported dependency versions. Apply the version rules in
  [ADR-014](adr/014-unified-release-train.md).
- For a Jackson baseline change, verify the documented [Jackson support](../jsonapi-java-jackson3/README.md#jackson-support)
  with the [checks below](#dependency-baseline-acceptance).
- Check the publication inventory against the [five supported artifacts](adr/016-jackson-3-only-product-scope.md).
  Keep the retired Jackson 2 and standalone mapping artifacts out of the bundle.
- Check public guide Javadoc and source links against the proposed release version. Check class
  names in the generated Javadoc and check relative links and assets under `/core/<version>/`.
- Confirm required PR checks pass.

## Publication verification

Check the publish job and the deployment in the [Central Portal](https://central.sonatype.com/).
Before announcing availability, confirm all five `com.kazforge` artifacts are on Maven Central.
Verify signatures, the per-module `cyclonedx` SBOMs, and GitHub attestations for the primary JARs
(build provenance and the aggregate SBOM). Corrections to published artifacts require a new version.

Check that the [public guide](https://jsonapi.kazforge.com/) has the new version and that its API
reference links resolve for all five artifacts. If javadocs.dev is unavailable, link to source
Javadocs pinned to the same tag and label them as source.

## Snapshots

On a push to `main` that changes publishable inputs, the Release workflow can publish a snapshot
once Java CI passes. It uses the proposed version from the pending release PR and skips snapshot
publication if release-please created a stable release on that run. For a manual snapshot, run
[Publish snapshot](../.github/workflows/snapshots.yml) on a protected branch and supply the next
`X.Y.Z` version. Snapshot versions include the commit SHA and end in `-SNAPSHOT`.

## Documentation revisions

The [documentation revision workflow](../.github/workflows/docs-revisions.yml) publishes only when
all changed files in a `main` push are under `docs/site/`. It requires the original
`docs-site.tar.gz` on the current release and adds an immutable `docs-site-r<N>.tar.gz` asset.
Keep revisions compatible with that release's API. The portal uses the highest numbered revision
at the same guide URL. Leave released tags and existing assets in place.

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

Save the resulting `pom-default.xml` and `module.json` from
`jsonapi-java-jackson3/build/publications/mavenJava/`, then repeat with
`-PjacksonTestVersion=current`. Compare the Jackson dependencies in both sets of files. Both must
publish the documented minimums as ordinary versions, with no strict constraints, forced versions,
platforms, or ranges.

## Failure and retry

- If the release PR conflicts, resolve the conflict in favor of the release-please proposal and
  review the version again. If release-please fails before it creates the tag or release, check
  what already exists, fix the cause, and retry that job.
- If publication fails, open the run triggered by the GitHub Release. Check the upload log, the
  Central Portal deployment, and the version's Maven Central coordinates. If you confirm nothing
  reached Central and can fix the cause without changing the tagged commit, use **Re-run failed jobs**.
- If an upload is pending, wait. If its outcome is uncertain, resolve it with Sonatype before
  retrying. A published version needs no upload retry. If Central rejects the bundle or the tagged
  build needs a change, fix the issue in a new release. Leave the existing tag in place.
- If only documentation failed, retry the documentation job to avoid uploading the Maven bundle
  again.
