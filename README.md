# Citewise

[![CI](https://github.com/matheusvieirao/citewise/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/matheusvieirao/citewise/actions/workflows/ci.yml)

Citewise is a deterministic document review service for the fictional
property-management company **Northwind Residences**. It reads English plain-text
documents — lease amendments, expense reports, and resident notices — checks
them against a fictional internal rulebook, the Northwind House Rules (NHR),
and returns traceable findings with severity, character offsets, masked excerpts,
and suggestions.

> **Project status: all nine stages complete — web workspace and corpus tool.**
> The React + TypeScript + Vite workspace signs in with Keycloak OIDC
> Authorization Code + PKCE, turns pasted text into offset-highlighted findings,
> groups similar findings by rule code, records ignore/apply decisions, and
> paginates review history. The Python 3.12 corpus tool generates deterministic
> synthetic documents with ground truth and measures per-rule precision and
> recall against the running API. There is still no real deployment. See
> [Roadmap](#roadmap).

All names, documents, identifiers, and examples are fictional. Nothing here is
connected to a real employer, client, law, or personal data.

## What works now

- A Gradle Kotlin DSL build with a version catalog, two subprojects
  (`api-contract` and `server`), and a Gradle wrapper.
- `api-contract`: request and response DTOs with Bean Validation constraints.
- `server`: one Spring Boot application and Actuator health. `POST
  /api/v1/documents` validates the envelope, parses the `HEADER`, `BODY`, and
  `SIGNATURES` sections, runs the deterministic rules, and persists the
  review's metadata, source SHA-256, findings, and suggestions. The synchronous
  `WEB` path keeps source text only in memory; the durable `BATCH` path is
  described below.
- **Web review workspace.** The [web/](web/) React 19 + TypeScript 7 + Vite 8
  single-page app signs in through Keycloak with OIDC Authorization Code + PKCE.
  It submits pasted text to the analyst API, highlights findings by
  end-exclusive offsets, groups similar findings by rule code, lets the analyst
  apply a citation suggestion to the draft or ignore a finding with a recorded
  audit trail, and paginates history. Vite proxies `/api` to the backend in local
  development. See [web/README.md](web/README.md) and
  [ADR 0008](docs/adr/0008-web-finding-decisions.md).
- **Synthetic corpus and evaluator.** [tools/corpus/](tools/corpus/) is a Python
  3.12 CLI that deterministically generates 46 fictional Northwind documents
  with injected, known errors plus `ground_truth.json` (60 expected findings,
  exact rule code and offsets). Its `evaluate` command calls the running WEB API
  and reports per-rule precision and recall using exact code + span matching.
  See [tools/corpus/README.md](tools/corpus/README.md) and
  [ADR 0009](docs/adr/0009-synthetic-corpus-evaluation.md).
- Eight finding codes covering the seven rule families: amount in words,
  CPF/CNPJ check digits (including alphanumeric CNPJ), required type-specific
  fields, impossible or out-of-period dates, missing/repealed/incomplete NHR
  citations, and HEADER inconsistency. Details and accepted input formats are
  in [docs/rules.md](docs/rules.md).
- **PostgreSQL 16 + Flyway + JPA/Hibernate.** Five SQL migrations create the
  schema and seed the fictional NHR catalog plus six analysis profiles (one per
  document type and channel). Profiles are data: they choose which rules run
  and may override severities. `startup` validates the schema; it never
  auto-creates tables.
- **Queryable history.** `GET /api/v1/documents` returns newest-first pages with
  their findings and severity counts; `GET /api/v1/documents/{id}` returns one
  review. Page size is capped at 100. Listing five reviews with findings uses
  at most four SQL statements — the N+1 guard uses Hibernate statistics and is
  documented in [ADR 0002](docs/adr/0002-n-plus-one-safe-document-listing.md).
- **OAuth2 Resource Server and explicit access policy.** RS256 JWTs are
  validated against the local Keycloak realm's JWK set and issuer. People get
  authorities from `realm_access.roles` (`ANALYST`, `ADMIN`); machine tokens get
  `SCOPE_` authorities from the standard `scope` claim. A role never produces a
  scope authority and a scope never produces a role. Only health and the OpenAPI
  documentation are public; an unmapped route is denied to everyone. The
  BATCH-only prefix `/api/v1/batch/**` requires scope `documents:submit` and
  serves the asynchronous API.
- **Admin endpoints (now `ADMIN` only):**
  - `GET /api/v1/admin/analysis-profiles`, `GET /api/v1/admin/analysis-profiles/{id}`,
    `PUT /api/v1/admin/analysis-profiles/{id}` replace the enabled rules and
    severity overrides for a profile;
  - `GET /api/v1/admin/nhr-clauses`, `GET /api/v1/admin/nhr-clauses/{id}`,
    `POST /api/v1/admin/nhr-clauses`, `PUT /api/v1/admin/nhr-clauses/{id}`
    inspect, add, and change the status/replacement of NHR clauses.
  - `GET /api/v1/admin/dead-letters`, `POST /api/v1/admin/dead-letters/{id}/reprocess`,
    `POST /api/v1/admin/dead-letters/reprocess` and
    `POST /api/v1/admin/dead-letters/{id}/discard` inspect and resolve failed
    BATCH jobs.
  - `GET/POST /api/v1/admin/recipient-groups`, `PUT /api/v1/admin/recipient-groups/{id}`,
    `GET/POST /api/v1/admin/subscriptions`, `PUT /api/v1/admin/subscriptions/{id}`
    and `DELETE /api/v1/admin/subscriptions/{id}` manage who is notified and
    which rule codes they subscribe to.
  `ANALYST` gets `403` on these paths; an unauthenticated caller gets `401`.
- **Idempotent BATCH intake.** `POST /api/v1/batch/documents` with the
  `documents:submit` scope and an `Idempotency-Key` writes the review, a pending
  job row, and a client-scoped idempotency claim in **one transaction**, then
  returns `202 Accepted` and a `Location`. Same client + key + body returns the
  original document's current state without creating work; the same key with a
  different body is `409 RESOURCE_CONFLICT`. The client can poll
  `GET /api/v1/batch/documents/{id}` and only sees documents it submitted.
- **Worker, retries and dead letters.** The worker claims one due job at a time
  with `SELECT ... FOR UPDATE SKIP LOCKED`, processes it with the BATCH profile,
  and stores findings plus completion. Failures schedule exponential backoff;
  after the job's attempt limit (default 5) it becomes an `OPEN` dead letter with
  exception class and bounded message and its document becomes `FAILED`.
  Dead-letter rows never contain source text. `ADMIN` can list, reprocess one or
  many (reset attempts), or discard with a required reason. Discard wipes the
  source and is terminal.
- **Reconciliation and short-lived encrypted source.** A scheduled reconciler
  finds BATCH documents older than a time window that are still `RECEIVED` and
  creates a pending job only when none exists; reruns skip existing jobs. Every
  run records scanned/re-enqueued/skipped counts and per-document actions in
  PostgreSQL. Source text for BATCH is AES-256-GCM encrypted (random IV,
  document id as AAD) with a required environment key, has a 30-minute default
  TTL, is wiped on successful analysis, and is purged when expired. Re-analysis
  requires resubmission after expiry. See [ADR 0004](docs/adr/0004-durable-jobs-without-a-broker.md)
  and [ADR 0005](docs/adr/0005-short-lived-encrypted-source.md).
- **Rule subscriptions and notification outbox.** A subscription links a
  recipient group (name + e-mail address) to one rule code with two independent
  flags. `trigger=true` makes a finding of that code cause an e-mail;
  `visible=true` controls whether that code's findings are shown if an e-mail is
  sent. A trigger can therefore send a digest without revealing its own
  finding, and a visible rule can be shown by another rule's trigger. Profiles
  still decide which rules run; disabling a rule in a profile stops it before
  notifications are considered.
- **One digest per document per group.** When a WEB review completes, or the
  BATCH worker succeeds, the same transaction inserts at most one
  `notification_outbox` row per recipient group and document (unique
  constraint). Its body snapshots only that group's visible findings with their
  masked excerpts; hidden findings never appear. The dispatcher claims pending
  rows with `SELECT ... FOR UPDATE SKIP LOCKED`, retries SMTP failures with
  exponential backoff (5 attempts by default), records error class/message, and
  marks the final state `SENT` or `FAILED`. It sends via Spring Mail to Mailpit
  locally. Admin edits affect future reviews, not already queued digests.
- Findings carry character offsets into the original text, severity, messages,
  suggestions, and a whitespace-normalized excerpt capped at 120 characters.
  Tax IDs and known person-name field values are masked from excerpts.
- **Finding decisions.** Findings carry `id`, `resolution` (`OPEN`, `IGNORED`,
  `APPLIED`), and nullable `resolvedAt`, `resolvedBy` (JWT subject), and
  `appliedSuggestion` fields. `POST .../findings/{findingId}/ignore` records an
  ignored finding; `POST .../apply` records the exact chosen suggestion. The
  actions are one-way, idempotent for the same decision, conflict (`409`) with a
  different decision, and audit who/when. They do not change already-sent
  notifications. The UI applies only citation-span replacements to the browser
  draft; other suggestion text is advisory.
- RFC 9457 Problem Details for validation failures, malformed JSON, unsupported
  media types, unsupported methods, oversized requests, authentication (401,
  with a `WWW-Authenticate: Bearer` challenge), authorization (403), missing
  resources, and unexpected exceptions. Every error uses
  `application/problem+json` and includes a stable `code`.
- **Structured JSON logs with a correlation id.** Logs use the ECS JSON format.
  `X-Correlation-ID` is accepted when it is short and log-safe, generated
  otherwise, echoed on every response, and present as a top-level JSON field on
  the request-completion event. Raw document text, tax ids, and person names do
  not enter logs or persisted columns; a regression test submits all three
  while capturing logs and scanning every table.
- **Reproducible local stack.** The multi-stage [Dockerfile](Dockerfile) builds
  with the Gradle 9.9.4 + JDK 25 image and runs a bootable jar on JRE 25 as a non-root user
  (UID/GID `10001`) with a Docker `HEALTHCHECK` against `/actuator/health`.
  `docker compose up -d --build --wait` starts **app, PostgreSQL, Keycloak, and
  Mailpit** with health-gated dependencies.
- **Image delivery by digest.** `ci.yml` builds the container only after backend
  tests, the contract check, and the web and corpus jobs pass, tags it
  `ghcr.io/matheusvieirao/citewise:sha-<commit>`, and publishes its digest in
  the run summary. The manual `promote.yml` workflow runs behind GitHub
  Environments with required reviewers and only re-tags that same digest as
  `:staging` or `:production`; it never rebuilds and never deploys. Dependabot
  covers Gradle, Actions, Docker, npm for the web app, and pip for the corpus
  tool's development dependencies. See
  [Delivery and promotion](#delivery-and-promotion) and
  [ADR 0007](docs/adr/0007-promotion-by-image-digest.md).
- **Fail-fast startup.** Required datasource and security configuration is
  validated before the application starts. Missing or malformed security URLs
  name the offending property and exit instead of booting a half-configured API.
- A hard HTTP request-body limit of **262,144 bytes**, configurable with
  `CITEWISE_HTTP_MAXREQUESTBYTES`. Oversized bodies get a `413` problem,
  whether or not the client sends `Content-Length`.
- OpenAPI 3.1 with request/response examples, generated by springdoc. The
  committed contract is [docs/openapi.yaml](docs/openapi.yaml) and a test fails
  if it is stale.
- Unit, MVC, architecture, OpenAPI, Flyway, persistence, admin, security,
  deny-by-default, logging, privacy, batch crypto, idempotency, worker
  concurrency, dead-letter, reconciliation, subscription administration,
  trigger/visible matrix, digest outbox, SMTP retry, and finding-decision tests,
  including PostgreSQL via Testcontainers; the security tests use Spring
  Security's mock JWT support and need no running IdP. `web/` adds Vitest +
  Testing Library coverage for offsets, overlapping findings, grouping, API
  `401`/`403` handling, apply/ignore flows, stale drafts, and pagination.
  `tools/corpus/tests/` adds pytest coverage for the generator, ground truth,
  exact-span scoring, report formatting, and the HTTP client. JaCoCo reports;
  GitHub Actions runs backend tests/coverage, web tests/build, corpus lint/tests
  and generated-file freshness, the image pipeline, and an `oasdiff`
  compatibility check against the base branch.

## Architecture

Citewise is one Spring Boot modular monolith with a contracts-only module and
PostgreSQL. The same deterministic parser and rule engine serve the synchronous
`WEB` path and the `BATCH` worker; profiles, catalog, jobs, subscriptions, and
the notification outbox all live in the same database. There is no message
broker: `document_jobs` and `notification_outbox` are durable queues claimed
with `FOR UPDATE SKIP LOCKED`. Keycloak supplies RS256 JWTs and Mailpit is the
local fake SMTP server. The React workspace is a separate Vite app that signs in
  through Keycloak (Authorization Code + PKCE) and calls the same analyst API
  with its bearer token. Outside the deployable application, `tools/corpus/`
  is a Python CLI that generates synthetic inputs and evaluates the API's
  findings against its ground truth. See the [ADRs](docs/adr/) for the decisions
  behind the boundaries.

```mermaid
flowchart LR
    user["ANALYST / ADMIN"] -->|"bearer JWT"| api["Citewise app :8080"]
    browser["React web UI :5173"] -->|"OIDC code + PKCE"| kc["Keycloak :8081"]
    browser -->|"bearer JWT via /api proxy"| api
    batch["citewise-batch"] -->|"scope documents:submit"| api
    api -->|"issuer + JWKS"| kc
    api -->|"state + outboxes"| db[("PostgreSQL :5432")]
    api -->|"SMTP :1025"| mp["Mailpit :8025"]

    subgraph app["Spring Boot modular monolith"]
        direction TB
        web["WEB review (sync)"]
        intake["BATCH intake + Idempotency-Key"]
        admin["Admin APIs: profiles, catalog, dead letters, subscriptions"]
        rules["Parser + deterministic rule engine"]
        worker["Job worker: SKIP LOCKED, retries"]
        evaluator["Subscription evaluator"]
        dispatcher["Notification outbox dispatcher"]
        web --> rules
        intake --> worker
        worker --> rules
        rules --> evaluator
        evaluator --> dispatcher
    end

    api --> web
    api --> intake
    api --> admin
```

## Try it locally

### Run the complete stack with Docker Compose

Requirements: **Docker with Compose v2** (Docker Desktop works). From the
repository root:

```bash
docker compose up -d --build --wait
```

This builds the app image and starts **app** (<http://localhost:8080>),
**PostgreSQL**, **Keycloak** (<http://localhost:8081>), and **Mailpit**
(<http://localhost:8025>). `--wait` returns after the Compose health checks;
`docker compose ps` should show all four services as healthy. Keycloak imports
[the fictional local realm](keycloak/citewise-realm.json) at startup. Stop with
`docker compose down` (the named Postgres volume is kept) or
`docker compose down -v` to delete local data too. Use
`docker compose logs -f app` to follow the ECS JSON logs.

The Compose defaults are fictional local-only values, including the source
encryption key; see [.env.example](.env.example). You can override them with
shell environment variables or a root `.env`, which is ignored by git. The app
container reaches Keycloak over the Compose network at `http://keycloak:8080`
while validating the `http://localhost:8081` issuer carried by your tokens, so
no hostname override is needed.

### Open the web workspace

The React app is a separate Vite development process, not a Compose service yet.
With the API stack running, use Node.js 24+ and npm in a second terminal:

```bash
cd web
npm ci
npm run dev
```

Open <http://localhost:5173> and choose **Sign in with Keycloak**. The local
realm's public `citewise-cli` client is also configured for Authorization Code +
PKCE (`S256`) with `http://localhost:5173/*` redirect URIs, so use the fictional
`analyst` / `analyst_local_only` or `admin` / `admin_local_only` accounts from
the next section. Vite proxies `/api` and `/actuator` to the API on port 8080.
Defaults live in [web/.env.example](web/.env.example); see
[web/README.md](web/README.md) for decisions, scripts, and the exact UI
behaviour. The UI is not served by the container and no production web hosting
exists.

### Or run the app from source

This path needs **JDK 25** plus Docker for the dependencies. Start just the
three dependency services, then, in bash, export the local settings from
[.env.example](.env.example) and run Gradle:

```bash
docker compose up -d postgres keycloak mailpit
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/citewise
export SPRING_DATASOURCE_USERNAME=citewise
export SPRING_DATASOURCE_PASSWORD=citewise_local_only
export CITEWISE_SECURITY_ISSUER_URI=http://localhost:8081/realms/citewise
export CITEWISE_SECURITY_JWK_SET_URI=http://localhost:8081/realms/citewise/protocol/openid-connect/certs
export CITEWISE_SOURCE_ENCRYPTION_KEY=Y2l0ZXdpc2UtbG9jYWwtZGVtby1rZXktMzJieXRlcyE=
export SPRING_MAIL_HOST=localhost
export SPRING_MAIL_PORT=1025
./gradlew :server:bootRun
```

On Windows PowerShell, use:

```powershell
docker compose up -d postgres keycloak mailpit
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/citewise"
$env:SPRING_DATASOURCE_USERNAME = "citewise"
$env:SPRING_DATASOURCE_PASSWORD = "citewise_local_only"
$env:CITEWISE_SECURITY_ISSUER_URI = "http://localhost:8081/realms/citewise"
$env:CITEWISE_SECURITY_JWK_SET_URI = "http://localhost:8081/realms/citewise/protocol/openid-connect/certs"
$env:CITEWISE_SOURCE_ENCRYPTION_KEY = "Y2l0ZXdpc2UtbG9jYWwtZGVtby1rZXktMzJieXRlcyE="
$env:SPRING_MAIL_HOST = "localhost"
$env:SPRING_MAIL_PORT = "1025"
.\gradlew.bat :server:bootRun
```

The credentials and client secrets are fictional local defaults for Compose,
documented in [.env.example](.env.example); the application has no embedded
datasource or client password. The Keycloak realm is local development
configuration (`sslRequired` is `none` and the password grant is enabled only
for curl convenience); do not reuse it as production configuration. The
Keycloak admin console is at <http://localhost:8081/admin/> using the local bootstrap
credentials from the same file.

`CITEWISE_SOURCE_ENCRYPTION_KEY` is required and must be a base64-encoded
32-byte key for AES-256-GCM. The value shown above and in `.env.example` is a
local-only fictional key; supply a real secret manager value outside local
development and never commit `.env`.

Mailpit is a fake local SMTP server: the defaults above point at its SMTP port
`1025`; the captured messages appear at <http://localhost:8025>. Nothing is
delivered to real recipients. The sender defaults to
`no-reply@citewise.example.invalid` (fictional); set
`CITEWISE_NOTIFICATIONS_FROM_ADDRESS` to change it.

While the server is running, health and the OpenAPI documentation are public:

```bash
curl http://localhost:8080/actuator/health
```

OpenAPI UI: <http://localhost:8080/swagger-ui.html>

OpenAPI JSON: <http://localhost:8080/v3/api-docs>

### Get a local token

The realm contains two fictional people, a public CLI client, and one machine client. These local
demo values are also the Compose defaults:

- `analyst` / `analyst_local_only` → realm role `ANALYST`;
- `admin` / `admin_local_only` → realm role `ADMIN`;
- `citewise-batch` / `citewise-batch-local-only` → confidential machine client
  using client credentials and the `documents:submit` scope.

`citewise-cli` is the public local client for obtaining user tokens with the
password grant for curl, and it is also the PKCE `S256` client used by the web
workspace. With `jq` available in bash:

```bash
export ANALYST_TOKEN=$(curl -sS -X POST \
  http://localhost:8081/realms/citewise/protocol/openid-connect/token \
  -d grant_type=password -d client_id=citewise-cli \
  -d username=analyst -d password=analyst_local_only | jq -r .access_token)

export ADMIN_TOKEN=$(curl -sS -X POST \
  http://localhost:8081/realms/citewise/protocol/openid-connect/token \
  -d grant_type=password -d client_id=citewise-cli \
  -d username=admin -d password=admin_local_only | jq -r .access_token)

export BATCH_TOKEN=$(curl -sS -X POST \
  http://localhost:8081/realms/citewise/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=citewise-batch \
  -d client_secret=citewise-batch-local-only | jq -r .access_token)
```

In PowerShell, use `Invoke-RestMethod` with the same form fields and read
`.access_token` from the response. The local realm refuses to grant
`documents:submit` to the two user accounts (`invalid_scope`); their tokens
contain a realm role, not that scope.

### Call the API

A complete fictional request is in
[docs/examples/resident-notice.json](docs/examples/resident-notice.json). With
the server running and `ANALYST_TOKEN` exported, this returns `201 Created`
with one `CITATION_INCOMPLETE` warning and candidate suggestions:

```bash
curl -sS -i http://localhost:8080/api/v1/documents \
  -H "Authorization: Bearer $ANALYST_TOKEN" \
  -H 'Content-Type: application/json' \
  --data-binary @docs/examples/resident-notice.json
```

The response is computed from the submitted text. The `201` response schema and
a realistic example are also in [docs/openapi.yaml](docs/openapi.yaml). An
empty or blank `text` is still rejected with `400 VALIDATION_FAILED`; missing
fields inside the document are findings, not request errors.

Every persisted finding now has an `id` and a `resolution` (`OPEN`, `IGNORED`, or
`APPLIED`). Record a decision with the finding's numeric id:

```bash
curl -sS -X POST \
  -H "Authorization: Bearer $ANALYST_TOKEN" \
  "http://localhost:8080/api/v1/documents/<document-id>/findings/<finding-id>/ignore"
curl -sS -X POST \
  -H "Authorization: Bearer $ANALYST_TOKEN" -H 'Content-Type: application/json' \
  -d '{"suggestionIndex":0}' \
  "http://localhost:8080/api/v1/documents/<document-id>/findings/<finding-id>/apply"
```

The finding must belong to the document (`id`). A conflicting decision returns
`409 RESOURCE_CONFLICT`; repeating the identical decision returns the recorded
finding. These actions store the JWT subject and timestamp; the suggestion text
is stored for `APPLIED`. The API never receives or stores source text for WEB
documents.

The response's `id` can be read back and the history listed with the same
analyst token. Profile and catalog administration needs `ADMIN_TOKEN`:

```bash
curl -H "Authorization: Bearer $ANALYST_TOKEN" \
  "http://localhost:8080/api/v1/documents?page=0&size=20"
curl -H "Authorization: Bearer $ANALYST_TOKEN" \
  http://localhost:8080/api/v1/documents/<id>
curl -H "Authorization: Bearer $ADMIN_TOKEN" \
  http://localhost:8080/api/v1/admin/analysis-profiles
curl -H "Authorization: Bearer $ADMIN_TOKEN" \
  http://localhost:8080/api/v1/admin/nhr-clauses
```

### Submit through the BATCH channel

The machine client submits the same fictional document asynchronously:

```bash
curl -sS -i -X POST http://localhost:8080/api/v1/batch/documents \
  -H "Authorization: Bearer $BATCH_TOKEN" \
  -H 'Idempotency-Key: resident-notice-2026-03-14-001' \
  -H 'Content-Type: application/json' \
  --data-binary @docs/examples/resident-notice.json
```

This returns `202 Accepted`, a `Location` such as
`/api/v1/batch/documents/<id>`, and a body with status `RECEIVED`. The in-process
scheduler runs the worker every two seconds by default. Poll the BATCH resource
with the same machine token; once the worker completes it, `status` is
`COMPLETED` and the findings are present:

```bash
curl -H "Authorization: Bearer $BATCH_TOKEN" \
  http://localhost:8080/api/v1/batch/documents/<id>
```

Repeating the same `Idempotency-Key` and body returns the same document's current
state without creating another job. Reusing the key with a different body is
`409 RESOURCE_CONFLICT`. A missing header is `400 VALIDATION_FAILED`.
`ADMIN` can inspect and resolve failed jobs:

```bash
curl -H "Authorization: Bearer $ADMIN_TOKEN" \
  "http://localhost:8080/api/v1/admin/dead-letters?page=0&size=20"
# then POST .../dead-letters/{id}/reprocess, POST .../dead-letters/reprocess
# with {"ids":[...]}, or POST .../dead-letters/{id}/discard with {"reason":"..."}
```

### Subscribe a group and inspect the digest

An `ADMIN` first creates a recipient group, then links rule codes to it. The
response `id` of the group goes into `recipientGroupId`; the example below uses
`1`, so replace it with the id returned by the first call:

```bash
curl -sS -X POST http://localhost:8080/api/v1/admin/recipient-groups \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Northwind Compliance","emailAddress":"compliance@northwind.example"}'
curl -sS -X POST http://localhost:8080/api/v1/admin/subscriptions \
  -H "Authorization: Bearer $ADMIN_TOKEN" -H 'Content-Type: application/json' \
  -d '{"recipientGroupId":1,"ruleCode":"CITATION_INCOMPLETE","trigger":true,"visible":true}'
```

The flags are independent: `trigger=true` makes a finding of that code cause an
e-mail; `visible=true` decides whether its findings are included in an e-mail
that another subscription triggered. For example, subscribing
`MISSING_REQUIRED_FIELD` with `trigger=true, visible=false` sends a digest
without showing that finding, while `CITATION_INCOMPLETE` with
`trigger=false, visible=true` is shown only when some other rule actually
triggers. Both flags false have no effect.

Now submit the familiar resident notice through either `POST /api/v1/documents`
or the BATCH endpoint. The completion transaction inserts one `PENDING` outbox
row for the group; the scheduler sends due rows every two seconds. Open
<http://localhost:8025> to see the message: one digest for this document and
group, with the visible finding's code, message, masked excerpt, and suggestions.
Changing subscriptions later affects future reviews only; an already queued
digest keeps its snapshot. The outbox also retries failed SMTP sends and records
its attempt count and last error in PostgreSQL.

Calling an endpoint without a token returns `401` Problem Details with
`WWW-Authenticate: Bearer`. An analyst calling an admin route gets `403`; the
machine token using `documents:submit` can use the BATCH API and gets `403` on
user and admin routes. User roles cannot use BATCH endpoints. The explicit
policy is:

| Caller | Authority | `/api/v1/documents/**` | `/api/v1/admin/**` | `/api/v1/batch/**` |
| --- | --- | --- | --- | --- |
| no token | — | 401 | 401 | 401 |
| `analyst` | realm role `ANALYST` | allowed | 403 | 403 |
| `admin` | realm role `ADMIN` | allowed | allowed | 403 |
| `citewise-batch` | scope `documents:submit` | 403 | 403 | allowed |

`GET /actuator/health` and OpenAPI/Swagger paths are the explicit public
allow-list. Other Actuator paths require `ADMIN`. All remaining paths are
denied for every caller. Run `docker compose down` to stop the local services;
the PostgreSQL volume is kept.

## Error contract

All errors use RFC 9457 `application/problem+json`:

```json
{
  "type": "urn:citewise:problem:validation-failed",
  "title": "Request validation failed",
  "status": 400,
  "detail": "One or more request fields are invalid.",
  "instance": "/api/v1/documents",
  "code": "VALIDATION_FAILED",
  "errors": [
    {
      "field": "text",
      "message": "text must not be blank"
    }
  ]
}
```

`type` is a stable URN for the problem class; `code` is the machine-readable
code. Validation errors add `errors[].field` and `errors[].message`. An
authentication problem is `401 UNAUTHENTICATED` with a `WWW-Authenticate: Bearer`
challenge; an authenticated caller without the required role or scope gets
`403 ACCESS_DENIED`. Internal exceptions return a generic message and never
echo exception details or request content. Because authorization is explicit
and deny-by-default, an unmapped API path is also rejected before routing: it
gets `401` without a token and `403` for a caller with no matching access rule.

| HTTP status | `code` | Meaning |
| --- | --- | --- |
| 400 | `VALIDATION_FAILED` | A request field violates the contract. |
| 400 | `MALFORMED_REQUEST` | Missing, malformed, or wrongly typed JSON. |
| 401 | `UNAUTHENTICATED` | A bearer token is missing or invalid. |
| 403 | `ACCESS_DENIED` | The caller lacks the required role or scope. |
| 404 | `RESOURCE_NOT_FOUND` | No resource exists at the requested path. |
| 405 | `METHOD_NOT_ALLOWED` | The HTTP method is not supported for the route. |
| 413 | `REQUEST_TOO_LARGE` | The body exceeds the configured limit. |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | The request is not `application/json`. |
| 409 | `RESOURCE_CONFLICT` | A write conflicts with existing state: duplicate NHR clause, reused `Idempotency-Key` with a different body, or a dead letter that cannot be resolved as requested. |
| 500 | `INTERNAL_ERROR` | An unexpected error occurred. |

## Build and test

```bash
./gradlew build
```

That runs the complete test suite (Docker/Testcontainers required) and the JaCoCo
report. Locally the HTML report is at
`server/build/reports/jacoco/test/html/index.html`. CI uploads the report as the
`jacoco-coverage` artifact. There is no arbitrary coverage threshold.

The listing guard can be run alone:

```bash
./gradlew :server:test --tests '*DocumentListingNPlusOneTest'
```

It intentionally fails with the previous naive implementation (`6` statements)
and passes with the bounded-query implementation (at most `4` statements for a
page of five reviews).

The security-focused checks can be run alone:

```bash
./gradlew :server:test \
  --tests '*EndpointAccessMatrixTest' \
  --tests '*SecurityAccessIntegrationTest' \
  --tests '*LoggingPrivacyIntegrationTest' \
  --tests '*RequiredSecurityConfigurationTest'
```

`EndpointAccessMatrixTest` discovers MVC and Actuator handler mappings and
probes every endpoint without a token and with a wrong role or scope. A new
endpoint on a path that is not in the explicit policy fails the test.

The asynchronous processing checks can be run alone:

```bash
./gradlew :server:test --tests 'io.github.matheusvieirao.citewise.batch.*'
```

They cover AES-GCM round trips and tampering, same-key concurrency, worker
contention with `SKIP LOCKED`, exponential retry timing, dead-letter
reprocess/discard, source expiry, and idempotent reconciliation.

The notification and subscription checks can be run alone:

```bash
./gradlew :server:test --tests 'io.github.matheusvieirao.citewise.notifications.*'
```

They cover the admin subscription lifecycle, all `trigger`/`visible`
combinations, one digest per document per group, profile independence, BATCH
success/failure enqueue behavior, and outbox retry/success. Tests use a
capturing mail gateway; they do not require Mailpit or a real SMTP server.

The Stage 8 decision API and web workspace can be checked with:

```bash
./gradlew :server:test --tests '*DocumentFindingResolutionIntegrationTest'
cd web
npm ci
npm test
npm run build
```

The Vitest + Testing Library suite has 22 tests in six files and needs no
Keycloak, browser, or running backend: it mocks `fetch` and supplies an explicit
auth context. It covers offset/mark segmentation, overlapping and zero-length
findings, finding grouping, API `401`/`403` mapping, apply/ignore flows, stale
drafts, and paginated history. CI runs it in a separate `web` job before the
container image job.

The Stage 9 corpus tool can be checked from `tools/corpus`:

```bash
python -m venv .venv
# PowerShell: .\.venv\Scripts\Activate.ps1
# bash:       source .venv/bin/activate
python -m pip install -r requirements.txt
ruff check .
ruff format --check .
python -m pytest
python -m citewise_corpus generate --check
```

The 13 pytest tests cover generator determinism and committed-corpus freshness,
corpus composition, offset validity, exact-span matching, false positives from
duplicates or wrong spans, false negatives, undefined rates, report formatting,
input validation, and the HTTP JSON/bearer client. The `corpus` CI job runs the
same checks without calling a live API.

### Synthetic corpus evaluation

The table below is the only quality-metric result in this README. It was
measured against the local Compose stack on 2026-12-18 with the committed
`tools/corpus/generated/` corpus, from `tools/corpus` with the virtualenv
active:

```bash
export CITEWISE_CORPUS_PASSWORD=analyst_local_only   # bash
# PowerShell: $env:CITEWISE_CORPUS_PASSWORD = "analyst_local_only"
python -m citewise_corpus evaluate
```

The defaults target `http://localhost:8080`, issuer
`http://localhost:8081/realms/citewise`, public client `citewise-cli`, and user
`analyst`. The corpus has 46 synthetic documents and 60 expected findings. A
prediction is a true positive only when `ruleCode` and the exact end-exclusive
`start`/`end` span match one expected finding in the same document. The
evaluator counts duplicates and wrong spans as false positives and missed
expectations as false negatives; the report also includes the per-rule
expected/predicted/TP/FP/FN counts (see [tools/corpus/README.md](tools/corpus/README.md)
and [ADR 0009](docs/adr/0009-synthetic-corpus-evaluation.md)).

| Rule code | Precision | Recall |
| --- | ---: | ---: |
| `AMOUNT_WORDS_MISMATCH` | 1.000 | 1.000 |
| `INVALID_TAX_ID` | 1.000 | 1.000 |
| `MISSING_REQUIRED_FIELD` | 1.000 | 1.000 |
| `INVALID_DATE` | 1.000 | 1.000 |
| `CITATION_NOT_FOUND` | 1.000 | 1.000 |
| `CITATION_REPEALED` | 1.000 | 1.000 |
| `CITATION_INCOMPLETE` | 1.000 | 1.000 |
| `HEADER_INCONSISTENCY` | 1.000 | 1.000 |

These values describe this deterministic synthetic-template corpus only. They
are a regression benchmark, not production accuracy, a random sample, or a
generalisation claim. Running the evaluator creates synthetic WEB reviews in
the local database; it does not delete them.

The build uses the versions pinned in
[gradle/libs.versions.toml](gradle/libs.versions.toml):

- Java 25 (Temurin 25.0.5.1 LTS), Kotlin 2.4.21, Spring Boot 4.2.1, Gradle
  9.9.4;
- springdoc-openapi 3.3.0, JUnit Jupiter 6.1.3 (managed by the Spring Boot
  BOM), ArchUnit 1.5.1, MockK 1.14.13, JaCoCo 0.8.16;
- PostgreSQL 16.16 (container image), Flyway 12.11.0, Hibernate 7.4.18.Final,
  Testcontainers 2.0.5, Keycloak 26.8.3, and Mailpit 1.35.1 (container images);
  Spring Security 7.2.1 and Spring Mail are supplied by the Spring Boot BOM. Security tests use
  `spring-security-test` mock JWTs and do not start Keycloak.
- Web: React 19.3.1, React DOM 19.3.1, React Router 7.18.8, oidc-client-ts 3.5.0,
  Vite 8.4.4, TypeScript 7.1.2, Vitest 5.1.2, jsdom 31.3.0, Testing Library
  React 16.3.3 and jest-dom 8.0.0. CI uses Node.js 24.
- Corpus: Python 3.12.10 locally (CI uses Python 3.12), `pytest==9.2.0`,
  `ruff==0.17.8`; runtime uses only the Python standard library.

The application uses Spring Boot's dependency management for libraries it
manages. `api-contract` declares only the Jakarta Validation API as an API
dependency.

### Regenerate the committed OpenAPI contract

The contract is generated through the running application context, not edited by
hand:

Linux/macOS:

```bash
CITEWISE_UPDATE_OPENAPI=true ./gradlew :server:test --tests '*OpenApiContractTest' --rerun-tasks
```

Windows PowerShell:

```powershell
$env:CITEWISE_UPDATE_OPENAPI = "true"
.\gradlew.bat :server:test --tests "*OpenApiContractTest" --rerun-tasks
Remove-Item Env:CITEWISE_UPDATE_OPENAPI
```

Commit the resulting [docs/openapi.yaml](docs/openapi.yaml). The normal
`./gradlew build` fails if the committed file differs from the generated one. CI
also runs `oasdiff breaking` against the base branch and fails on a breaking API
change.

### Regenerate the committed rule matrix

[docs/rule-matrix.md](docs/rule-matrix.md) is rendered from the seed profiles
and the registered rules. It is never edited by hand. Linux/macOS:

```bash
CITEWISE_UPDATE_RULE_MATRIX=true ./gradlew :server:test --tests '*RuleMatrixTest' --rerun-tasks
```

Windows PowerShell:

```powershell
$env:CITEWISE_UPDATE_RULE_MATRIX = "true"
.\gradlew.bat :server:test --tests "*RuleMatrixTest" --rerun-tasks
Remove-Item Env:CITEWISE_UPDATE_RULE_MATRIX
```

The normal build fails if the committed matrix is stale.

## Delivery and promotion

- **Image.** [Dockerfile](Dockerfile) builds with `gradle:9.9.4-jdk25` (bundled
  Gradle 9.9.4, no wrapper distribution download during the image build) and
  runs on `eclipse-temurin:25-jre`; it installs only `curl` for the health probe,
  runs as UID/GID `10001`, and copies only the bootable jar. The Docker
  `HEALTHCHECK` calls `/actuator/health`. [.dockerignore](.dockerignore) keeps
  git, local build output, and `.env` out of the context.
- **Compose.** [docker-compose.yml](docker-compose.yml) has `app`, `postgres`,
  `keycloak`, and `mailpit`. `app` waits for the other three to be healthy.
  Configuration comes from environment variables at runtime; the same image
  works in every environment.
- **CI image.** After `Build and test`, `OpenAPI compatibility`, and `Web tests
  and build` succeed, the `Container image` job builds with Buildx and, on a push to `main`, pushes
  `ghcr.io/matheusvieirao/citewise:sha-<full-commit>`. Pull requests build the
  same image without pushing. The job summary prints the immutable `sha256:...`
  digest. Workflow permissions are limited to `contents: read` and
  `packages: write`.
- **Promotion.** [promote.yml](.github/workflows/promote.yml) is manual
  (`workflow_dispatch`). Pick `environment=staging` or `production`, supply a
  full `sha256:` digest from a successful CI run, and wait for the required
  reviewer approval in that GitHub Environment. The job then runs only
  `docker buildx imagetools create` to point
  `ghcr.io/matheusvieirao/citewise:<environment>` at the supplied digest, and
  reads the tag back to prove it has the **same digest**. It has no checkout, no
  image build, no environment-specific Dockerfile, no cloud credentials, and no
  deployment step. Repository environments `staging` and `production` are each
  configured with required reviewer `matheusvieirao`; see
  [ADR 0007](docs/adr/0007-promotion-by-image-digest.md).
- **Dependabot.** [.github/dependabot.yml](.github/dependabot.yml) covers Gradle
  (`/`), GitHub Actions (`/.github/workflows`), Docker (`/`), npm
  (`/web/package.json`, the React app), and pip
  (`/tools/corpus/requirements.txt`, a real development-dependency file).

To run a one-off promotion after reviewing the CI image digest:

```bash
gh workflow run promote.yml --repo matheusvieirao/citewise \
  -f environment=staging -f digest=sha256:<digest>
```

The workflow never deploys to a running environment. `:staging` and
`:production` are mutable registry pointers; the digest is the immutable
identity and rollback is another approval-gated promotion of an older digest.
There is no cloud infrastructure, staging server, or production deployment in
this project.

## Project layout

```text
api-contract/       DTOs only; no Spring or persistence dependencies
server/             the single deployable Spring Boot application
  src/main/kotlin/  application code
  src/test/kotlin/  tests
Dockerfile           multi-stage JDK 25 build -> JRE 25 non-root runtime + healthcheck
.dockerignore        excludes git, local build output, IDE files, and .env
docker-compose.yml   app, PostgreSQL, Keycloak, and Mailpit for local use
docs/openapi.yaml   committed, generated OpenAPI 3.1 contract
docs/openapi-err-ignore.md reviewed per-operation exceptions for the Stage 4 auth switch and Stage 5 probe removal
docs/rule-matrix.md committed, generated profile/rule matrix
docs/rules.md       deterministic rule and input-format reference
docs/adr/           architecture decision records
keycloak/           local realm export: two fictional users, public CLI/PKCE client, machine client
web/                React 19 + TypeScript + Vite app, package-lock.json, Vitest tests (see web/README.md)
tools/corpus/       Python 3.12 generator/evaluator package, tests, README, generated/ JSON, pinned dev deps
server/src/main/resources/db/migration/  Flyway migrations and reference-data seed
server/src/main/kotlin/.../{admin,batch,catalog,config,error,http,notifications,openapi,review,rules,security,web}/  application code
gradle/             version catalog and wrapper
.github/workflows/  ci.yml (build, web, corpus, contract, SHA-tagged image) and promote.yml (digest retag)
.github/dependabot.yml  Gradle, Actions, Docker, npm, and pip manifests
```

Architecture decisions: [ADR 0001](docs/adr/0001-modular-monolith-with-contract-module.md)
(modular monolith and contract-only module) and
[ADR 0002](docs/adr/0002-n-plus-one-safe-document-listing.md) (bounded-query
listing and the N+1 guard), plus
[ADR 0003](docs/adr/0003-deny-by-default-jwt-authorization.md) (role/scope
separation and the deny-by-default matrix),
[ADR 0004](docs/adr/0004-durable-jobs-without-a-broker.md) (PostgreSQL jobs,
`SKIP LOCKED`, retries, dead letters, reconciliation) and
[ADR 0005](docs/adr/0005-short-lived-encrypted-source.md) (short-lived AES-GCM
source retention for BATCH), plus
[ADR 0006](docs/adr/0006-rule-subscriptions-and-digest-outbox.md) (rule
subscriptions, trigger/visible semantics, and the e-mail outbox), and
[ADR 0007](docs/adr/0007-promotion-by-image-digest.md) (build once by commit
SHA and promote the same image digest through approval-gated environments).
[ADR 0008](docs/adr/0008-web-finding-decisions.md) records the web finding
decisions, offset highlighting, and OIDC PKCE flow.
[ADR 0009](docs/adr/0009-synthetic-corpus-evaluation.md) records the synthetic
corpus, exact-span matching, and the split between local measurement and CI.

## Configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `CITEWISE_HTTP_MAXREQUESTBYTES` | `262144` | Maximum accepted request body size in bytes. |
| `SPRING_DATASOURCE_URL` | — | JDBC URL of the PostgreSQL database. |
| `SPRING_DATASOURCE_USERNAME` | — | Database user. |
| `SPRING_DATASOURCE_PASSWORD` | — | Database password (local fake value in Compose). |
| `CITEWISE_SECURITY_ISSUER_URI` | — | Required OAuth2 issuer (`http://localhost:8081/realms/citewise` locally). Startup fails fast if missing or malformed. |
| `CITEWISE_SECURITY_JWK_SET_URI` | — | Required RS256 JWK set URL. Startup fails fast if missing or malformed. |
| `CITEWISE_SOURCE_ENCRYPTION_KEY` | — | Required base64-encoded 32-byte AES-256-GCM key for the BATCH source column. Startup fails if missing or invalid. |
| `SPRING_MAIL_HOST` | `localhost` | SMTP host for the digest dispatcher; local Compose maps Mailpit on localhost. |
| `SPRING_MAIL_PORT` | `1025` | SMTP port (Mailpit fake SMTP). |
| `CITEWISE_NOTIFICATIONS_FROM_ADDRESS` | `no-reply@citewise.example.invalid` | Fictional sender address validated at startup. |

The web app has its own Vite variables in [web/.env.example](web/.env.example):
`VITE_OIDC_AUTHORITY`, `VITE_OIDC_CLIENT_ID`, `VITE_OIDC_REDIRECT_URI`,
`VITE_OIDC_POST_LOGOUT_REDIRECT_URI`, and optional `VITE_API_BASE_URL`. Vite
loads them at build/dev-server start from `web/.env.local` or the process
environment. Defaults match the local realm (`citewise-cli`, PKCE `S256`,
`http://localhost:5173/callback`) and same-origin `/api`.

The corpus evaluator accepts `CITEWISE_CORPUS_PASSWORD` for the local
password grant (or `--password`), or `CITEWISE_CORPUS_TOKEN`/`--token` to use an
existing bearer token instead. Use `--base-url`, `--issuer`, `--client-id`,
`--username`, `--documents`, and `--ground-truth` to override its local
defaults; `--json-report PATH` writes the full per-rule result as JSON.

Copy `.env.example` only if your tooling needs a local environment file. Never
commit `.env`; it is ignored. Flyway and JPA validate the schema; Hibernate does
not create or alter tables. The `KEYCLOAK_*` and `KC_HOSTNAME` variables in
that file are read by Compose and by the realm import placeholders; they are
not application settings. `docker-compose.yml` starts four services: PostgreSQL,
Keycloak, Mailpit, and the `app` service built from the local Dockerfile. The app
container receives `SPRING_DATASOURCE_*`, the Keycloak issuer (public localhost
issuer) and internal JWK URL, the source key, and Mailpit SMTP settings through
its Compose environment; no secrets are baked into the image. Mailpit's UI is
exposed only for local inspection. For a source run, `SPRING_MAIL_HOST` defaults
to `localhost`; Compose sets it to `mailpit`.

`docs/openapi-err-ignore.md` records the reviewed contract exceptions: the
Stage 4 change (ten existing business operations stop allowing anonymous
access) and the Stage 5 correction that removes the accidentally documented
test-only `/api/v1/batch/probe` path in favour of the real BATCH API. Exceptions
are per operation; any other breaking change still fails.

The batch tunables live under `citewise.batch` (Spring relaxed binding also
accepts environment overrides): `max-attempts=5`, `initial-backoff=2s`,
`max-backoff=1m`, `source-ttl=30m`, `worker-interval-ms=2000`,
`reconciliation-interval-ms=300000`, `reconciliation-window=60s`,
`reconciliation-batch-size=100`, and `worker-max-jobs-per-tick=100`. The
notification dispatcher has `citewise.notifications` tunables:
`max-attempts=5`, `initial-backoff=2s`, `max-backoff=1m`,
`dispatch-interval-ms=2000`, `max-messages-per-tick=100`, and the validated
`from-address`. `citewise.scheduling.enabled=true` is the shared gate for the
background schedulers. Test configuration sets it to false so integration tests
drive the worker, reconciler, and dispatcher deterministically.

## Trade-offs

- **One modular monolith and PostgreSQL queues, not a broker.** Deployment and
  local reproduction stay small, and document/job/outbox state commits in one
  database transaction. The cost is that processing holds a row lock during
  local CPU work and that there is no broker fan-out; claim/lease splitting is
  the path if analysis becomes slow or calls external I/O.
- **Short-lived encrypted source instead of source-less async.** Durable BATCH
  can survive a restart and be reconciled because the text waits encrypted for a
  bounded TTL. The cost is a static key (no KMS/rotation), a hard expiry, and
  backups/WAL that may retain old ciphertext after logical deletion.
- **At-least-once notifications.** The outbox retries and gives up after a
  bounded number of attempts, with errors recorded. SMTP cannot be exactly-once
  with a local transaction; a crash after SMTP accepted a digest can resend it.
  Failed e-mail rows need operator handling.
- **Snapshot semantics for digests.** A digest is built once from visible flags
  at review completion; later subscription or group edits apply to future
  reviews only. That makes a queued message auditable but not dynamically
  editable.
- **One-way finding decisions, browser-only draft.** Decisions are durable audit
  records (`OPEN` → `IGNORED`/`APPLIED`) without a reopen endpoint; the WEB API
  never stores the document, so applying a suggestion edits only the browser
  draft and clears the snapshot until re-analysis. Only citation suggestions
  are literal replacements; other advice is intentionally not auto-inserted.
- **Vite dev proxy instead of cross-origin web delivery.** `/api` stays
  same-origin locally and no backend CORS is opened. The cost is that the web UI
  is not in Compose and has no production static host or TLS setup yet.
- **Synthetic-template benchmark instead of a representative corpus.**
  Deterministic templates and exact-span matching make the Stage 9 evaluator
  reproducible, reviewable, and sensitive to missed or misplaced findings.
  The cost is that its per-rule precision/recall describe only this synthetic
  corpus: it is not a random sample, a real-client dataset, or evidence of
  production accuracy.
- **Build once, promote by digest.** Environment-specific builds are impossible
  by design; runtime configuration differs only through environment variables.
  Promotion depends on an approved GHCR retag and does not include a real
  deployment or signing/attestation/SBOM gate.
- **Development identity and fake mail.** Keycloak with H2, HTTP, a password
  grant for curl, and Mailpit are intentionally local-only conveniences, not
  production security or deliverability.

## Known limitations (Stage 9)

- The web workspace runs through the Vite development server (`cd web && npm
  run dev`) and is not a Compose service, a production static build, or a
  deployed site. `npm run preview` does not proxy `/api`. Token renewal is not
  silent; an expired session asks for sign-in again. The local public
  `citewise-cli` client still enables direct access grants for curl, which is
  development-only configuration.
- Finding decisions are one-way: there is no undo, reopen, or edit endpoint.
  Ignored findings remain in the review with an `IGNORED` badge and still count
  toward the stored severity counts. Decisions do not retract notifications
  already queued or sent. Only citation suggestions get an **Apply suggestion**
  button; advisory suggestions require manual editing, and applying clears the
  old snapshot until the analyst runs the analysis again. History is read-only
  and cannot reconstruct source text. There are no admin, BATCH, catalog, or
  subscription screens in this stage.

- The corpus is a deterministic synthetic-template regression benchmark, not a
  random or independent sample of real documents. The README's per-rule
  precision/recall values describe only those 46 templates; they are not a
  generalisation or production-accuracy claim. Rules, profiles, catalog data,
  or templates can change the values, so re-run the documented command and
  update the table when they do. CI checks the generator, corpus freshness,
  lint, and unit tests; it does not call a live API. The evaluator has no
  persisted metric history or threshold gate and leaves synthetic WEB reviews
  in the local database.
- Notification delivery is **at least once**. The dispatcher sends inside a
  row-locked transaction and marks the row `SENT` on success; a crash after SMTP
  accepted the message but before commit may resend it on the next pass. There
  is no delivery receipt or bounce handling. After the configured attempts a
  message becomes `FAILED`; there is no admin endpoint to list or retry failed
  e-mail rows, and Mailpit is only a local fake SMTP server (messages are not
  persisted to disk and never reach real recipients).
- Recipient groups can be created, renamed, and re-addressed, but not deleted;
  deleting a subscription is supported. There is no channel abstraction beyond
  e-mail in this stage: new recipients receive e-mail through the one SMTP
  configuration. There is no webhook, SMS, template editor, unsubscribe link,
  HTML digest, or per-user subscription login. Group changes apply to future
  reviews; queued rows keep the recipient/subject/body snapshot taken when the
  review completed. Outbox rows and failed rows are not pruned in this stage.

- `WEB` remains synchronous and still keeps source text only in memory. BATCH
  text is encrypted at rest in `document_reviews.source_ciphertext` for at most
  the TTL (30 minutes by default) and is wiped when analysis succeeds, on
  discard, or by the periodic expiry purge. A worker that stays down past the
  TTL loses its retry input; reprocessing an expired dead letter returns `409`
  and the client must resubmit. There is one static encryption key and no key
  rotation or KMS integration; the same key must be available to every worker
  instance.
- The worker and reconciler are scheduled inside the application process, not a
  separate deployment. Multiple instances are safe at the row level through
  `SKIP LOCKED`, but there is no broker, distributed tracing of jobs, admin UI,
  or endpoint to list reconciliation runs (they are recorded in PostgreSQL).
  Reconciliation only creates a missing job for old `RECEIVED` documents; it
  never resets a pending retry or automatic dead letters, and an inconsistent
  job state requires operator investigation. Idempotency claims are retained
  indefinitely and are scoped per machine client from the JWT `azp`.
- A BATCH polling response returns the current document state; it does not
  include retry counts or dead-letter details. Those are visible to admins via
  the dead-letter endpoints.
- The local Keycloak is development configuration: H2 storage in an ephemeral
  container, HTTP allowed, a public password-grant client for curl, and fake
  demo credentials. It is not a production identity setup. JWT signature
  (RS256), issuer, and time claims are validated; audience validation and token
  revocation/Introspection are not configured. No rate limiting is provided.
- An NHR clause's identity (article/paragraph/item) is immutable after creation;
  admins change its status and replacement. Clauses are not deleted. There is
  no optimistic locking on admin edits yet.
- Delivery stops at the registry: there is no hosted staging/production
  environment, cloud deployment, TLS reverse proxy, or runtime that pulls a
  promoted tag. The promote workflow proves digest propagation only. Compose
  builds the local image and does not automatically pull promoted tags. There
  is no image signing, SBOM/vulnerability gate, or provenance attestation.
- The amount-in-words parser intentionally accepts a documented English subset.
  Unrecognized prose is ignored rather than reported as a mismatch.
- No production traffic, users, or real-world quality claims are made. The
  only quality metrics quoted here are the per-rule precision/recall measured
  by the command above on the committed synthetic corpus. Python 3.12+ is
  needed for the corpus tool; Node.js 24+ is needed for the web workspace.

## What I would do next

All nine stages are delivered; these are post-brief improvements, not missing
stage scope.

1. **Production hardening before a real deployment:** managed secret store/KMS
   and key rotation, TLS and a reverse proxy, real SMTP with bounce handling,
   image signing/SBOM/scanning, rate limiting, audit/log retention, database
   backup and restore drills, and admin retry/pruning for failed notifications.
2. **Web polish after feedback:** an undo/reopen decision path, bulk grouped
   actions, keyboard-first navigation, a browser-based e2e/accessibility pass
   against real Keycloak, and a static production web container with a proxy.
3. **Operate the queues:** archive/prune idempotency claims, outbox rows, and
   reconciliation history; expose read-only job/reconciliation status; add
   tracing and alerts around old pending jobs and failed deliveries.
4. **Broaden evidence before changing rules or claims:** build an independent,
   representative corpus and compare it with the deterministic synthetic
   benchmark. Re-run the documented Stage 9 evaluate command whenever rules,
   profiles, catalog data, or templates change. Keep the optional broker swap
   or Spring Boot migration branch out of scope unless requested.

## Roadmap

The project brief defines seven backend stages followed by a two-part Phase 2.
Each stage ends with a green build and a review stop.

- [x] **Stage 1 — Foundation:** skeleton, contract module, error handling,
  OpenAPI, CI.
- [x] **Stage 2 — Rules and parser:** deterministic rules, parser with original
  offsets, edge-case tests, seed catalog/profiles, and generated rule matrix.
- [x] **Stage 3 — Persistence:** PostgreSQL, Flyway, JPA, database-backed
  profiles and catalog with admin updates, the N+1 proof and fix, Testcontainers.
- [x] **Stage 4 — Security:** Keycloak/OAuth2, RBAC/scopes, deny-by-default
  coverage, structured logs and privacy tests.
- [x] **Stage 5 — Asynchronous processing:** jobs, SKIP LOCKED workers, retries,
  dead letters, reconciliation, idempotency, and encrypted text retention.
- [x] **Stage 6 — Notifications:** subscriptions, trigger/visible matrix, digest
  outbox, Mailpit.
- [x] **Stage 7 — Delivery:** Docker, Compose, digest promotion, Dependabot,
  full README and ADRs.
- [x] **Stage 8 — Web:** React + TypeScript (Vite), OIDC + PKCE, offset
  highlighting, grouping, ignore/apply actions, paginated history, Vitest.
- [x] **Stage 9 — Corpus tool:** Python 3.12 generator/evaluator with 46
  synthetic documents and ground truth, per-rule precision and recall, pytest,
  ruff, and CI.
