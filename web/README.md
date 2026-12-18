# Citewise web workspace

React 19 + TypeScript 7 + Vite 8 single-page workspace for Citewise. It signs in
through Keycloak with OIDC Authorization Code + PKCE, lets an analyst paste a
plain-text document, highlights findings by their end-exclusive character
offsets, groups similar findings by rule code, records finding decisions, and
paginates the persisted review history.

## Run locally

Prerequisite: the Citewise API and its PostgreSQL/Keycloak/Mailpit Compose stack
are running at <http://localhost:8080> (see the repository root README).
You need Node.js 24 or newer and npm.

```bash
cd web
npm ci
npm run dev
```

Open <http://localhost:5173> and choose **Sign in with Keycloak**. Use the
fictional local accounts from the root README: `analyst` / `analyst_local_only`
or `admin` / `admin_local_only`.

The Vite development server proxies `/api` and `/actuator` to
<http://localhost:8080>. The checked configuration uses the realm's public
`citewise-cli` client, whose Keycloak settings require PKCE `S256` and allow the
`http://localhost:5173/*` redirect URI. The realm export defines minimal
`basic` (access-token `sub`) and `profile` (`preferred_username`) scopes and
assigns both to `citewise-cli`; the UI requests `openid profile`, and the
client's existing realm-role mapper supplies roles. Copy [.env.example](.env.example) to
`web/.env.local` only to override values:

- `VITE_OIDC_AUTHORITY` (default `http://localhost:8081/realms/citewise`)
- `VITE_OIDC_CLIENT_ID` (default `citewise-cli`)
- `VITE_OIDC_REDIRECT_URI` (default `<current origin>/callback`)
- `VITE_OIDC_POST_LOGOUT_REDIRECT_URI` (default `<current origin>/`)
- `VITE_API_BASE_URL` (optional API origin; default is same-origin `/api`)

The browser stores the OIDC user in `sessionStorage` via `oidc-client-ts`.
An expired or missing token produces a clear `401` message with a
**Sign in again** action; a wrong role produces a `403` message. The app does not
silently call privileged endpoints or hide authorization errors.

## Scripts

```bash
npm test        # Vitest + Testing Library, jsdom
npm run build   # tsc --noEmit and vite build
npm run preview # static preview (does not proxy; use the Vite dev path locally)
```

## What is in the UI

- **Review workspace:** document type, paste area, optional property/reporting
  metadata, **Load example**, **Analyze document**, and **Clear**.
- **Highlighted text:** a pure segmenter splits the reviewed snapshot at every
  finding boundary. Overlapping findings share one combined striped mark (no
  nested `<mark>`), and zero-length findings (for example a missing HEADER field)
  appear as a small marker at their insertion point.
- **Grouped findings:** groups by `rule code` and preserves first-review order;
  every finding shows offset, severity, excerpt, message, suggestions, and
  resolution state.
- **Decisions:** **Ignore finding** records `IGNORED`; **Apply suggestion**
  records `APPLIED` with the exact suggestion text. The API stores the JWT
  subject and timestamp. Repeating the same decision is idempotent; a conflicting
  decision is a `409 RESOURCE_CONFLICT`. There is no undo in this stage.
  Decisions do not change notifications that were already queued or sent.
- **Apply semantics:** only suggestions for citation rules are canonical
  replacement text, so only those show **Apply suggestion**. Applying replaces
  the finding's span in the browser draft and marks the finding `APPLIED`; the
  current snapshot is cleared and you run **Analyze document** again to verify
  the edited draft. Other suggestion texts are advisory and are shown without
  an apply button. The server never stores the source text for WEB.
- **History:** newest-first server-side pagination (`size=5` in the UI), page
  controls, severity counts, resolution counts, and read-only finding details.
  The browser does not try to reconstruct source text for historical reviews.
- **Stale-draft protection:** editing the textarea after a review marks the
  snapshot stale, disables decisions and apply buttons until re-analysis, and
  continues to show highlights against the reviewed snapshot.

## Tests

`npm test` runs the Vitest suite with Testing Library. It covers the pure
highlight segmenter (offsets, nested/identical overlaps, zero-length markers,
clamping), rendered `<mark>` segments and keyboard-accessible actions, finding
grouping and resolution counts, the API client including `401`/`403` problem
mapping, the full review flow (analyze, apply citation suggestion, ignore
finding, stale draft), and paginated history. Tests replace `fetch` with a
typed mock and use an explicit `AuthContext` value; they never need a running
Keycloak or backend.

Decisions and limits are explained in [ADR 0008](../docs/adr/0008-web-finding-decisions.md).
