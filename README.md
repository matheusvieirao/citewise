# Citewise

[![CI](https://github.com/matheusvieirao/citewise/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/matheusvieirao/citewise/actions/workflows/ci.yml)

Citewise is a deterministic document review service for the fictional
property-management company **Northwind Residences**. It reads English plain-text
documents — lease amendments, expense reports, and resident notices — checks
them against a fictional internal rulebook, the Northwind House Rules (NHR),
and returns traceable findings with severity, character offsets, masked excerpts,
and suggestions.

> **Project status: Stage 4 of 9 complete — security and observability.** This
> is a public portfolio project built in reviewable stages. The API is now a
> stateless OAuth2 Resource Server: people use `ANALYST` or `ADMIN` realm roles
> and the machine client uses the `documents:submit` scope. Every endpoint is
> denied by default, structured JSON logs carry a correlation id, and the
> profile/catalog administration from Stage 3 is protected. See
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
  review's metadata, source SHA-256, findings, and suggestions. The full
  source text is **not** stored.
- Eight finding codes covering the seven rule families: amount in words,
  CPF/CNPJ check digits (including alphanumeric CNPJ), required type-specific
  fields, impossible or out-of-period dates, missing/repealed/incomplete NHR
  citations, and HEADER inconsistency. Details and accepted input formats are
  in [docs/rules.md](docs/rules.md).
- **PostgreSQL 16 + Flyway + JPA/Hibernate.** Two SQL migrations create the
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
  BATCH-only prefix `/api/v1/batch/**` requires scope `documents:submit` and is
  reserved for the Stage 5 batch API.
- **Admin endpoints (now `ADMIN` only):**
  - `GET /api/v1/admin/analysis-profiles`, `GET /api/v1/admin/analysis-profiles/{id}`,
    `PUT /api/v1/admin/analysis-profiles/{id}` replace the enabled rules and
    severity overrides for a profile;
  - `GET /api/v1/admin/nhr-clauses`, `GET /api/v1/admin/nhr-clauses/{id}`,
    `POST /api/v1/admin/nhr-clauses`, `PUT /api/v1/admin/nhr-clauses/{id}`
    inspect, add, and change the status/replacement of NHR clauses.
  `ANALYST` gets `403` on these paths; an unauthenticated caller gets `401`.
- Findings carry character offsets into the original text, severity, messages,
  suggestions, and a whitespace-normalized excerpt capped at 120 characters.
  Tax IDs and known person-name field values are masked from excerpts.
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
  deny-by-default, logging, and privacy tests, including PostgreSQL via
  Testcontainers; the security tests use Spring Security's mock JWT support and
  need no running IdP. JaCoCo reports; GitHub Actions for build/test/coverage
  and an `oasdiff` compatibility check against the base branch.

## Try it locally

Requirements: **JDK 25 and Docker** (for PostgreSQL and Keycloak). The Gradle
wrapper downloads Gradle itself. Start the local dependencies from the
repository root:

```bash
docker compose up -d
```

Wait until `docker compose ps` shows `postgres` and `keycloak` as healthy.
Keycloak imports [the fictional local realm](keycloak/citewise-realm.json) on
startup. Then, in bash, export the local settings from
[.env.example](.env.example) and start the application:

```bash
export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/citewise
export SPRING_DATASOURCE_USERNAME=citewise
export SPRING_DATASOURCE_PASSWORD=citewise_local_only
export CITEWISE_SECURITY_ISSUER_URI=http://localhost:8081/realms/citewise
export CITEWISE_SECURITY_JWK_SET_URI=http://localhost:8081/realms/citewise/protocol/openid-connect/certs
./gradlew :server:bootRun
```

On Windows PowerShell, use:

```powershell
docker compose up -d
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/citewise"
$env:SPRING_DATASOURCE_USERNAME = "citewise"
$env:SPRING_DATASOURCE_PASSWORD = "citewise_local_only"
$env:CITEWISE_SECURITY_ISSUER_URI = "http://localhost:8081/realms/citewise"
$env:CITEWISE_SECURITY_JWK_SET_URI = "http://localhost:8081/realms/citewise/protocol/openid-connect/certs"
.\gradlew.bat :server:bootRun
```

The credentials and client secrets are fictional local defaults for Compose,
documented in [.env.example](.env.example); the application has no embedded
datasource or client password. The Keycloak realm is local development
configuration (`sslRequired` is `none` and the password grant is enabled only
for curl convenience); do not reuse it as production configuration. The
Keycloak admin console is at <http://localhost:8081/admin/> using the local bootstrap
credentials from the same file.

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

`citewise-cli` is a public local client for obtaining user tokens with the
password grant (the Phase 2 UI will use Authorization Code + PKCE). With `jq`
available in bash:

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

Calling an endpoint without a token returns `401` Problem Details with
`WWW-Authenticate: Bearer`. An analyst calling an admin route gets `403`; the
machine token using `documents:submit` gets `403` on user and admin routes.
The machine-only `/api/v1/batch/**` prefix is already protected but has no
production endpoint until Stage 5. The explicit policy is:

| Caller | Authority | `/api/v1/documents/**` | `/api/v1/admin/**` | `/api/v1/batch/**` |
| --- | --- | --- | --- | --- |
| no token | — | 401 | 401 | 401 |
| `analyst` | realm role `ANALYST` | allowed | 403 | 403 |
| `admin` | realm role `ADMIN` | allowed | allowed | 403 |
| `citewise-batch` | scope `documents:submit` | 403 | 403 | reserved for Stage 5 |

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
| 409 | `RESOURCE_CONFLICT` | An admin write conflicts with existing data, such as a duplicate NHR clause. |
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

The build uses the versions pinned in
[gradle/libs.versions.toml](gradle/libs.versions.toml):

- Java 25 (Temurin 25.0.5.1 LTS), Kotlin 2.4.21, Spring Boot 4.2.1, Gradle
  9.9.4;
- springdoc-openapi 3.3.0, JUnit Jupiter 6.1.3 (managed by the Spring Boot
  BOM), ArchUnit 1.5.1, MockK 1.14.13, JaCoCo 0.8.16;
- PostgreSQL 16.16 (container image), Flyway 12.11.0, Hibernate 7.4.18.Final,
  Testcontainers 2.0.5, and Keycloak 26.8.3 (container image); Spring Security
  7.2.1 is supplied by the Spring Boot BOM. Security tests use
  `spring-security-test` mock JWTs and do not start Keycloak.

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

## Project layout

```text
api-contract/       DTOs only; no Spring or persistence dependencies
server/             the single deployable Spring Boot application
  src/main/kotlin/  application code
  src/test/kotlin/  tests
docs/openapi.yaml   committed, generated OpenAPI 3.1 contract
docs/openapi-err-ignore.md reviewed per-operation exception for the Stage 4 auth switch
docs/rule-matrix.md committed, generated profile/rule matrix
docs/rules.md       deterministic rule and input-format reference
docs/adr/           architecture decision records
keycloak/           local realm export: two fictional users, user CLI client, machine client
server/src/main/resources/db/migration/  Flyway migrations and reference-data seed
server/src/main/kotlin/.../{admin,catalog,config,error,http,openapi,review,rules,security,web}/  application code
gradle/             version catalog and wrapper
.github/workflows/  CI
```

Architecture decisions: [ADR 0001](docs/adr/0001-modular-monolith-with-contract-module.md)
(modular monolith and contract-only module) and
[ADR 0002](docs/adr/0002-n-plus-one-safe-document-listing.md) (bounded-query
listing and the N+1 guard), plus
[ADR 0003](docs/adr/0003-deny-by-default-jwt-authorization.md) (role/scope
separation and the deny-by-default matrix).

## Configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `CITEWISE_HTTP_MAXREQUESTBYTES` | `262144` | Maximum accepted request body size in bytes. |
| `SPRING_DATASOURCE_URL` | — | JDBC URL of the PostgreSQL database. |
| `SPRING_DATASOURCE_USERNAME` | — | Database user. |
| `SPRING_DATASOURCE_PASSWORD` | — | Database password (local fake value in Compose). |
| `CITEWISE_SECURITY_ISSUER_URI` | — | Required OAuth2 issuer (`http://localhost:8081/realms/citewise` locally). Startup fails fast if missing or malformed. |
| `CITEWISE_SECURITY_JWK_SET_URI` | — | Required RS256 JWK set URL. Startup fails fast if missing or malformed. |

Copy `.env.example` only if your tooling needs a local environment file. Never
commit `.env`; it is ignored. Flyway and JPA validate the schema; Hibernate does
not create or alter tables. The `KEYCLOAK_*` and `KC_HOSTNAME` variables in
that file are read by Compose and by the realm import placeholders; they are
not application settings. `docker-compose.yml` starts PostgreSQL and Keycloak
only — the app is still started with Gradle until the Stage 7 image and Compose
service exist.

`docs/openapi-err-ignore.md` records the one intentional contract change of
Stage 4: the ten existing business operations stop allowing anonymous access.
The CI exception is per operation and any other breaking change still fails.

## Known limitations (Stage 4)

- Only the synchronous `WEB` flow exists. The source text is not persisted, so
  a persisted review can be read but re-analysis needs the original text again.
  The `/api/v1/batch/**` prefix is protected for scope `documents:submit`, but
  the actual batch submission endpoint, encrypted source column, worker, and
  jobs arrive in Stage 5.
- The local Keycloak is development configuration: H2 storage in an ephemeral
  container, HTTP allowed, a public password-grant client for curl, and fake
  demo credentials. It is not a production identity setup. JWT signature
  (RS256), issuer, and time claims are validated; audience validation and token
  revocation/Introspection are not configured. No rate limiting is provided.
- An NHR clause's identity (article/paragraph/item) is immutable after creation;
  admins change its status and replacement. Clauses are not deleted. There is
  no optimistic locking on admin edits yet.
- No asynchronous batch processing, notifications, full application container,
  Mailpit, or web UI exist yet. The Compose file starts PostgreSQL and Keycloak;
  the app container and remaining services arrive in Stage 7. There is no
  deployment.
- The amount-in-words parser intentionally accepts a documented English subset.
  Unrecognized prose is ignored rather than reported as a mismatch.
- No production traffic, benchmarks, users, or quality metrics are claimed.
  Per-rule precision and recall will come only from the Stage 9 corpus
  evaluator. Python and Node.js are not needed at this stage.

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
- [ ] **Stage 5 — Asynchronous processing:** jobs, SKIP LOCKED workers, retries,
  dead letters, reconciliation, idempotency, and encrypted text retention.
- [ ] **Stage 6 — Notifications:** subscriptions, trigger/visible matrix, digest
  outbox, Mailpit.
- [ ] **Stage 7 — Delivery:** Docker, Compose, digest promotion, Dependabot,
  full README and ADRs.
- [ ] **Stage 8 — Web:** React + TypeScript (Vite), OIDC + PKCE, offset
  highlighting, grouping, ignore/apply actions, paginated history, Vitest.
- [ ] **Stage 9 — Corpus tool:** Python 3.12 generator/evaluator with ground
  truth, per-rule precision and recall, pytest and ruff.
