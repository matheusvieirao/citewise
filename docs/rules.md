# Citewise rules and document format

This document describes the deterministic review behavior and database-backed
reference data as of Stage 4. All examples use
the fictional Northwind Residences and its fictional internal rulebook, the
Northwind House Rules (NHR). No real law, institution, or person is involved.

The generated [rule matrix](rule-matrix.md) shows which rules are enabled for
each database profile and which default severity applies.

## Document format

A document is English plain text with three section markers on their own lines:

```text
HEADER
Property: Northwind Residences - Pine Terrace
Reporting Period: 2026-03-01 to 2026-03-31
Document Date: 2026-03-14

BODY
Free text; amounts, dates, CPF/CNPJ values, and NHR citations are found here.

SIGNATURES
Property: Northwind Residences - Pine Terrace
Reporting Period: 2026-03-01 to 2026-03-31
```

Markers are case-insensitive; an optional trailing colon is accepted. Inside
`HEADER` and `SIGNATURES`, labelled fields use `Label: value` on one line.
Fields with empty or whitespace-only values are treated as absent. The first
non-blank occurrence of a label wins when a label is repeated.

The required `HEADER` fields depend on the document type:

| Document type | Common required fields | Type-specific required fields |
| --- | --- | --- |
| `LEASE_AMENDMENT` | `Property`, `Reporting Period`, `Document Date` | `Tenant`, `Unit`, `Effective Date` |
| `EXPENSE_REPORT` | `Property`, `Reporting Period`, `Document Date` | `Submitted By`, `Expense Category`, `Total Amount` |
| `RESIDENT_NOTICE` | `Property`, `Reporting Period`, `Document Date` | `Recipient`, `Unit`, `Notice Type` |

`Reporting Period` uses `YYYY-MM-DD to YYYY-MM-DD`. Recognized dates elsewhere
in the text are ISO dates (`YYYY-MM-DD`) and English day-month-year dates such
as `29 February 2024`, `29 Feb 2024`, or `29th February 2024`.

## Rules

Every rule receives a parsed document and a read-only `RuleCatalog`; rules do
no network or database access. Each finding contains a code, effective
severity, inclusive start and exclusive end character offsets in the original
source text, a masked excerpt of at most 120 characters, a message, and zero
or more suggestions. Findings are ordered by start offset, end offset,
rule order, message, and suggestions, so output is deterministic for the same
document and profile even when findings overlap.

| Rule code | Default severity | What it detects |
| --- | --- | --- |
| `AMOUNT_WORDS_MISMATCH` | ERROR | A numeric dollar amount disagrees with the amount in words that follows it. |
| `INVALID_TAX_ID` | ERROR | A CPF or CNPJ fails check-digit validation, including alphanumeric CNPJ. |
| `MISSING_REQUIRED_FIELD` | ERROR | A required `HEADER` field for the document type is absent or blank. |
| `INVALID_DATE` | ERROR | An impossible date, an invalid reporting period, or a date outside the reporting period. |
| `CITATION_NOT_FOUND` | ERROR | An NHR citation does not match any catalog clause or prefix of a clause. |
| `CITATION_REPEALED` | WARNING | The cited NHR clause exists but is repealed. Its replacement is suggested. |
| `CITATION_INCOMPLETE` | WARNING | A citation is missing a path component; up to three catalog candidates are suggested. |
| `HEADER_INCONSISTENCY` | WARNING | The `HEADER` property name or reporting period differs from `SIGNATURES` or request metadata. |

### AMOUNT_WORDS_MISMATCH

The numeric part accepts forms such as `$ 1,250.00`, `$1,250.00`, `$ 0.50`, and
`$ 1,250`. Whitespace, including line breaks, is allowed after `$` and around
the decimal point. The amount in words immediately follows the numeric amount,
optionally inside parentheses. Up to 999,999,999.99 is supported.

Recognized word forms include `zero dollars and 00/100`, `twelve dollars and
thirty-four cents`, `one thousand two hundred fifty dollars and 00/100`, and
`two million five hundred thousand dollars`. Hyphenated tens and optional
`and` inside the integer words are accepted. A numeric amount without a
recognized amount in words after it is not treated as a mismatch.

### INVALID_TAX_ID

CPF and CNPJ values are recognized with or without punctuation. CPF uses its two
module-11 check digits. A CNPJ has 12 base characters followed by two numeric
check digits. In the alphanumeric format the base may contain `0-9` and `A-Z`.
Each character is mapped to its ASCII code minus 48 before the module-11
calculation (the same rule as the traditional numeric format for digits). For
example, the official vector `12.ABC.345/01DE-35` is valid. Values made only of
the same repeated character are invalid.

### INVALID_DATE

Dates are checked against the real Gregorian calendar: `29 February 2024` is
valid, while `29 February 2023`, `2026-02-30`, and `2026-04-31` are not. When
the `HEADER` reporting period parses as a valid, non-inverted range, every
recognized date must fall between its inclusive start and end. A malformed
period or an inverted period produces a finding at the period value, without
cascading outside-range findings.

### Citation rules

The parser recognizes these NHR citation forms:

- full or partially omitted path after the article: `NHR Art. 12, §3, item II`,
  `NHR Art. 12, §3`, `NHR Art. 12, item II`, `NHR Art. 12`;
- a fragment without the article: `§3, item II`, `§3`.

An exact citation is looked up in the catalog. If it is `ACTIVE`, no finding is
emitted. If it is `REPEALED`, `CITATION_REPEALED` includes the replacement
clause as its suggestion.

If there is no exact match, only catalog entries that contain every supplied
component and have at least one additional path component are candidates. If
candidates exist, the citation is `CITATION_INCOMPLETE`; otherwise it is
`CITATION_NOT_FOUND`. At most three candidates are suggested.

The documented, deterministic ranking score for each candidate is:

```text
(ACTIVE ? 50 : 10) + 5 * suppliedComponents + max(0, 10 - 5 * extraComponents)
```

`extraComponents` is the candidate's number of path components minus the
citation's supplied components. Ties are broken by ascending article,
paragraph, and item. Thus active candidates rank above repealed ones and a
shallower matching clause ranks above a deeper one. For example, `§3, item II`
against the seed catalog suggests `NHR Art. 12, §3, item II`,
`NHR Art. 20, §3, item II`, and `NHR Art. 25, §3, item II`; a repealed match
with the same suffix loses to all three active matches.

### HEADER_INCONSISTENCY

The `HEADER` property name is compared with the `SIGNATURES` property name and
with request metadata `propertyName`. Comparison ignores case, surrounding
whitespace, and repeated internal whitespace. The reporting period is compared
with the `SIGNATURES` reporting period and with request metadata
`reportingPeriod`. Missing signature fields are not inconsistencies; missing
required `HEADER` fields are reported by `MISSING_REQUIRED_FIELD`. Each real
mismatch produces its own finding whose span is the relevant `HEADER` value.

## Analysis profiles

Which rules run is data. An `AnalysisProfile` maps one
`(documentType, channel)` pair to enabled rule codes, each with an optional
severity override. A disabled rule produces no findings. An override replaces
that rule's default severity for every finding it returns. Stage 3 stores both
the profiles and the NHR catalog in PostgreSQL. Flyway `V2` seeds six profiles;
all six enable every rule with default severities. The generated matrix and a
test make stale or invalid data visible.

`GET /api/v1/admin/analysis-profiles` lists the profiles and
`PUT /api/v1/admin/analysis-profiles/{id}` replaces the enabled-rule set,
including optional severity overrides. The next review immediately uses the
updated rows. The NHR catalog is managed through `/api/v1/admin/nhr-clauses`:
admins can add a clause and change its status or replacement. A clause's
article/paragraph/item identity is immutable, and clauses are not deleted. A
replacement must exist and be `ACTIVE`. These admin endpoints require the
`ADMIN` realm role; submitting and reading documents requires `ANALYST` or
`ADMIN`.

## HTTP security and logs

The API is an OAuth2 Resource Server validating RS256 JWTs from the local
Keycloak realm (issuer and JWK set from required environment configuration).
Realm roles become `ROLE_` authorities; OAuth2 scopes become `SCOPE_`
authorities, and neither family is inferred from the other. The
`/api/v1/batch/**` endpoints require scope `documents:submit`. Every path
outside health, OpenAPI documentation, and the explicit policies above is
denied. Unauthenticated callers get RFC 9457 `401 UNAUTHENTICATED` with a
Bearer challenge; wrong-role/scope callers get `403 ACCESS_DENIED`.

Console logs are ECS JSON lines. A validated or generated `X-Correlation-ID`
is echoed on the response and carried in the `correlationId` field of the
request log event. A regression test submits a tax id and a person name and
checks that neither appears in captured logs nor in any database column.

## Asynchronous BATCH processing

`POST /api/v1/batch/documents` requires the `documents:submit` scope and an
`Idempotency-Key` header. In one transaction it writes the accepted document,
its pending `document_jobs` row, and a client-scoped idempotency claim, then
returns `202 Accepted`. Repeating the same client, key, and request fingerprint
returns the original document's current state without creating new work; reusing
the key for another request returns `409 RESOURCE_CONFLICT`.
`GET /api/v1/batch/documents/{id}` is visible only to the client that submitted
it.

The worker selects due jobs with `SELECT ... FOR UPDATE SKIP LOCKED` and runs the
same parser, rule engine, BATCH analysis profile, and catalog snapshot as the
WEB path. A failure records the attempt, applies bounded exponential backoff
(2s, 4s, 8s, ... by default), and retries. After the job's `max_attempts`
(default 5) it moves to `dead_letters` with error class and bounded message,
while the document becomes `FAILED`. `ADMIN` can list dead letters, reprocess
one or many, or discard one with a required reason. Reprocessing resets the job's
attempts and source availability check; discard wipes the source and is
terminal.

A scheduled reconciler scans BATCH documents older than the configured window
that are still `RECEIVED`/`PROCESSING`. If a document has no job it creates one;
existing pending jobs are left untouched. Its run counters and re-enqueued
document actions are recorded in `reconciliation_runs` and
`reconciliation_actions`, so a second pass is a no-op.

## Rule subscriptions and e-mail digests

Analysis profiles decide which rules **run**. `recipient_groups` and
`notification_subscriptions` decide **who is notified** and about which rule
codes. Each subscription links one group to one rule code with two independent
flags:

| `trigger` | `visible` | Effect when the rule produces a finding |
| --- | --- | --- |
| true | true | Causes the group's digest and shows the finding. |
| true | false | Causes the digest but hides that finding. |
| false | true | Does not trigger an e-mail by itself; is shown if another subscription in the group triggers. |
| false | false | No effect. |

At the completion transaction of a `WEB` review or a successful `BATCH` job, one
`notification_outbox` row is inserted per group whose triggered rule matched.
There is at most one row per `(document_id, recipient_group_id)`. Its snapshot
body contains only that group's visible findings (already-masked excerpts,
messages, suggestions), never hidden findings or raw source text. A group with
no visible finding still gets its triggered digest with a generic no-visible-
findings sentence. Disabling a rule in the profile means it produces no finding
and its subscriptions cannot fire. Admin changes affect future reviews, not
already queued rows.

The scheduled dispatcher locks one due row at a time with
`FOR UPDATE SKIP LOCKED` and sends through Spring Mail to Mailpit locally. SMTP
failures retry with bounded exponential backoff and after the configured attempts
the row becomes `FAILED`. Delivery is at least once. Recipient groups and
subscriptions are managed only by `ADMIN` under `/api/v1/admin/**`; the digest
dispatcher has no admin inspection endpoint.

## Finding decisions from the web workspace

The React workspace highlights findings by their stored end-exclusive offsets,
groups similar findings by rule code, and shows the same suggestion strings
returned by the rules. Persisted findings carry `resolution` (`OPEN`, `IGNORED`,
or `APPLIED`), `resolvedAt`, `resolvedBy` (the JWT subject), and
`appliedSuggestion`. `POST /api/v1/documents/{documentId}/findings/{findingId}/ignore`
records an ignored finding. `POST .../apply` with a zero-based `suggestionIndex`
records the exact suggestion text. Repeating the same decision is idempotent; a
different or conflicting decision returns `409 RESOURCE_CONFLICT`. There is no
undo/reopen endpoint in this stage.

Only citation suggestions (`CITATION_NOT_FOUND`, `CITATION_REPEALED`,
`CITATION_INCOMPLETE`) are literal replacement strings. The web UI offers
**Apply suggestion** only for those; it replaces the finding span in the
`localhost:5173` browser draft, clears the old snapshot, and asks for a fresh
analysis. Other rule suggestions are advisory. The server never receives or
stores text for this WEB flow. Decisions are audit records and do not retract
notifications already queued or sent.

## Excerpts and privacy

The engine derives each excerpt from the finding's source span, collapses
whitespace, masks CPF/CNPJ-looking values (including invalid check-digit
values), masks values of person-name fields (`Tenant`, `Recipient`, `Resident`,
`Submitted By`, `Prepared By`) when they occur inside a span, and truncates to
120 characters. Rules never receive the raw text to put into messages except
through the parsed spans they inspect. The application persists the source SHA-256,
request metadata, review status, timestamps, and masked findings. WEB never
stores the source text. BATCH stores it only as AES-256-GCM ciphertext bound to
the document id, with a configured TTL, and clears that column after successful
analysis, discard, or expiry. E-mail digest bodies contain only the group-visible
findings with their masked excerpts and never the raw source. Re-analysing a
document requires submitting its text again.

## Current boundaries (Stage 8)

The synchronous `WEB` review (with its React/Vite workspace, OIDC PKCE login,
offset highlighting, grouping, decisions, and paginated history), asynchronous
`BATCH` processing, and e-mail notification digests to Mailpit exist.
PostgreSQL persists review metadata, findings, decisions, jobs, idempotency
claims, dead letters, reconciliation records, profiles, recipient groups,
subscriptions, e-mail outbox rows, and the NHR catalog; bearer authentication
enforces the ADMIN/ANALYST roles and machine scope. The web UI is not yet a
Compose service. There is no real SMTP delivery or real deployment yet; the
Stage 9 corpus evaluator remains. See the [README](../README.md#roadmap).
