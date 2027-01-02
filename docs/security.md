# Security triage

See the [public security policy](../SECURITY.md) for private reporting, supported versions, and
disclosure. Maintainers triage alerts and administer merge protection.

## Review alerts and pull requests

- Use the repository's [Security tab](https://github.com/kazforge/jsonapi-java/security) for
  Dependabot dependency alerts and CodeQL findings. Renovate opens dependency and security update
  PRs. Use `fix` for vulnerability-alert updates, as described in the
  [contributor guide](../CONTRIBUTING.md#open-a-pull-request).
- [Dependency Review](../.github/workflows/dependency-review.yml) fails when a PR introduces a
  High or Critical vulnerability in a runtime, development, or unknown-scope dependency. The
  `main` code-scanning rule blocks High and Critical CodeQL security findings in pull requests.
  Triage lower-severity findings even when these checks pass.
- Verify the fix for an applicable finding. If you dismiss an alert as inapplicable or decide
  against remediation, record the reason in GitHub. If a security fix requires raising a Jackson
  minimum, review it as a [compatibility change](architecture.md#public-api-ownership).

## Investigate dependency review failures

On same-repository PRs, Dependency Review submits the Gradle snapshot before checking the diff.
For fork PRs, [Dependency graph](../.github/workflows/dependency-graph.yml) generates the snapshot
and [Submit dependency graph](../.github/workflows/dependency-submission.yml) submits it from a
separate run. If Dependency Review reports a snapshot warning, check the submission logs and make
sure the base and head snapshots are available before rerunning the check. A passing review covers
the dependencies GitHub received and compared. Keep
[Gradle checksum verification](../CONTRIBUTING.md#dependency-verification) enabled as well.
