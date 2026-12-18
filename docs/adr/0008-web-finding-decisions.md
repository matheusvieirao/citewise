# ADR 0008: Web finding decisions, highlight segmentation, and PKCE login

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

Stage 8 adds a React + TypeScript + Vite workspace. It must show findings
highlighted by character offsets (including overlapping findings), group similar
findings, let an analyst apply a suggestion or ignore a finding with the ignored
decision recorded, paginate history, and sign in through Keycloak using OIDC
Authorization Code + PKCE. The existing WEB API deliberately does not retain
source text; decisions must not silently change that privacy property.

## Decision

### Read-only source, durable decisions

The browser keeps the pasted document in component state only. The existing
WEB completion stores the SHA-256, metadata, findings, and suggestions, never
the source. A review snapshot is immutable: editing the textarea marks it stale
and disables decisions until the analyst runs **Analyze document** again.

`document_findings` now carries `resolution` (`OPEN`, `IGNORED`, or `APPLIED`),
`resolved_at`, `resolved_by` (the JWT subject), and nullable
`applied_suggestion`. A check constraint requires the audit fields exactly when
resolved. The two new endpoints are under the existing user protected area:

- `POST /api/v1/documents/{documentId}/findings/{findingId}/ignore`
- `POST /api/v1/documents/{documentId}/findings/{findingId}/apply` with
  `{ "suggestionIndex": n }`

They lock the finding row, verify it belongs to the document, and return the
updated `FindingResponse`. Repeating the same decision returns the existing
record; a conflicting decision returns `409 RESOURCE_CONFLICT`; an out-of-range
suggestion or missing finding is `400`/`404`. There is no undo/reopen endpoint in
this stage, so decisions are audit records rather than editable flags. Decisions
also do not rewrite notifications already queued or sent.

### Applying a suggestion edits only the browser draft

Only `CITATION_INCOMPLETE`, `CITATION_NOT_FOUND`, and `CITATION_REPEALED`
suggestions are canonical replacement strings for the finding span. Their
**Apply suggestion** button sends the chosen index, records `APPLIED` with the
exact suggestion text, replaces the finding's end-exclusive span in the browser
draft, clears the old snapshot, and asks the analyst to analyze again. Other
suggestions are advisory prose (for example "Verify the tax ID") and are shown
without an apply button; inserting them literally would corrupt the document.
The backend accepts any suggestion index but does not receive or store source
text, so it cannot and does not claim the edit succeeded semantically.

### Offset highlighting without nested marks

`buildHighlightModel(text, findings)` collects every span boundary, clamps to
the text, and emits adjacent non-empty segments. Each segment lists every
finding covering it: overlapping findings become one combined mark with the
strongest severity and a striped style, not nested `<mark>` elements. Zero-width
findings (for example a missing HEADER field) render as a small marker at their
insertion offset. The reviewed snapshot is displayed in a `<pre>` with the
original text preserved, so offsets are visible without modifying the editable
textarea.

### OIDC Authorization Code + PKCE

The browser uses `oidc-client-ts` `UserManager` with the realm's public
`citewise-cli` client (already configured with `standardFlowEnabled` and PKCE
`S256`, plus the localhost:5173 redirect URI). The export defines minimal
`basic` (access-token `sub`) and `profile` (`preferred_username`) scopes, and the
UI requests `openid profile`; the client's realm-role mapper already supplies
roles. It redirects through Keycloak and completes the code exchange
on `/callback`; it does not use the password grant. Tokens live in
`sessionStorage`, and API calls add the bearer token. A `401` shows a
**Sign in again** action; a `403` is shown as a permission problem.

The Vite dev server proxies `/api` and `/actuator` to `localhost:8080`, keeping
the browser on one origin locally. The Keycloak client also allows a post-logout
redirect to the localhost:5173 origin. The local public client still allows
direct access grants for curl convenience; it is development configuration.

## Consequences and limits

- Decisions are one-way in this stage; correcting one means resubmitting the
  document. Ignored findings remain visible in the review with an `IGNORED`
  badge and are still included in the stored severity counts.
- History is read-only and paginated server-side (page size five in the UI);
  source text cannot be reconstructed from a historical review.
- The web app is run through Vite for local development and is not served by
  Compose yet. There is no web production container, CDN, or real deployment.
  `npm run preview` does not proxy the API. There is no silent token renewal;
  an expired token asks for sign-in again.
- No UI for BATCH operations, admin catalog/profile/subscription management, or
  notification outbox exists. The UI uses the user API only.
- `web/package-lock.json` pins the tested toolchain; Dependabot tracks npm. The
  Stage 8 tests use jsdom and mocked `fetch`, not a live browser/Keycloak run.

## Verification

Vitest + Testing Library cover pure and rendered offset highlighting, including
nested/identical overlaps and zero-length markers; finding grouping and
resolution counts; the API client’s `401`/`403` problem mapping; a full review
flow with a citation apply and an ignore; stale-draft disabling; and paginated
history. Backend integration tests cover ignore/apply audit fields, idempotent
repeats, conflicts, validation, ownership, and unauthenticated access. The
Stage 8 report records the local live smoke against the real
PostgreSQL/Keycloak/Mailpit Compose stack.
