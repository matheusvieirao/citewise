# ADR 0007: Build once with a commit tag, promote the same image digest

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

The delivery requirement is an image built by CI, tagged by the commit SHA, and
promoted to staging and production without rebuilding per environment. Promotion
must pass through GitHub Environments with required approval. There is no real
deployment target in this portfolio stage, so the registry tags are the end of
the delivery path.

## Decision

### Build once in CI

`Dockerfile` is a two-stage build: `gradle:9.9.4-jdk25` supplies Gradle 9.9.4
and JDK 25 to compile the bootable jar without downloading the wrapper
distribution from the network, and `eclipse-temurin:25-jre` is the
runtime. The runtime installs only `curl` for the healthcheck, creates a
dedicated non-root `citewise` user (UID/GID `10001`), copies just
`server-0.1.0.jar`, exposes `8080`, and declares a `HEALTHCHECK` against
`/actuator/health`.

The `Container image` job in `ci.yml` needs both `build` and `contract` to pass.
On a push to `main`, GitHub Actions logs in to GHCR with its short-lived
`GITHUB_TOKEN` and pushes:

`ghcr.io/matheusvieirao/citewise:sha-<commit-sha>`

with OCI source/revision labels. On pull requests the same image is built but
not pushed. The job records the result's `sha256` digest in the step summary.
The workflow explicitly disables provenance attestations so the reported digest
is the single image manifest digest, not a wrapper index; this keeps promotion
verification straightforward at the cost of no SLSA attestation in this stage.

### Promote by environment-gated retag only

`.github/workflows/promote.yml` is `workflow_dispatch` only. It accepts a target
`environment` (`staging` or `production`) and a full source `digest`
(`sha256:<64 hex>`), and the job is bound to the GitHub Environment of the same
name. Both repository environments are configured with required reviewer
approval, so the job does not receive its token, registry login, or steps until
the owner approves the pending deployment. The workflow also rejects anything
other than `refs/heads/main`.

After approval it logs in to GHCR, verifies the source digest resolves, and runs
only registry metadata operations:

```text
docker buildx imagetools create --tag ghcr.io/matheusvieirao/citewise:<environment> \
  ghcr.io/matheusvieirao/citewise@sha256:<digest>
```

It then reads back the target tag and fails unless its manifest digest equals
the input digest. There is no checkout, no `docker build`, and no Dockerfile
reference in the promote workflow. The `staging` and `production` tags are
therefore mutable pointers to the same immutable image bytes; rollback means
approving an older formerly built digest. No environment-specific secrets or
configuration are baked into either image; runtime configuration stays in
environment variables at deployment time. The workflow stops at the registry:
it does not deploy, run containers, or use cloud credentials, as required.

### Consequences and limits

- A digest is the artifact identity; commit-SHA tags are convenient immutable
  references, and environment tags are deliberately mutable. Promotion is
  auditable in Actions plus environment approval history.
- Only the manually approved digest should ever be promoted. The workflow
  validates format and digest identity, but an authorized reviewer is still
  responsible for selecting a digest reported by a successful CI run.
- There is no signing, attestation, SBOM gate, or vulnerability scanner in this
  stage. GHCR availability and repository package permissions are operational
  dependencies. No hosted staging/production deployment or secret store is
  claimed.
- If the GitHub plan/account cannot enforce required reviewers for these
  environments, the workflow falls back to its branch guard and digest checks
  but that would not satisfy the approval gate; this must be verified in
  repository settings before real use. The Stage 7 report records the
  configured environments.

## Verification

Local `docker build` produced an image whose `Config.User` is `10001:10001` and
whose healthcheck calls the public Actuator endpoint. `docker compose up -d
--build --wait` reached healthy for app, PostgreSQL, Keycloak, and Mailpit, and
real user/BATCH tokens plus the notification flow worked through the app
container. CI builds and pushes the commit-SHA image; the promotion workflow is
validated by `actionlint` and remains protected by the required-reviewer
environments.
