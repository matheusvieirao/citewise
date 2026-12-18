# Reviewed OpenAPI breaking-change exceptions

The CI runs `oasdiff breaking` against the main branch. This file records the
two reviewed exceptions. Any other breaking change still fails.

The public health and OpenAPI documentation endpoints remain anonymous and are
not listed here.

## Stage 4: authentication became mandatory

Adding the Stage 4 OAuth2 Resource Server deliberately makes authentication
mandatory on every existing business endpoint. These ten per-operation entries
are the complete reviewed exception for that change.

- GET /api/v1/documents — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- POST /api/v1/documents — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- GET /api/v1/documents/{id} — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- GET /api/v1/admin/analysis-profiles — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- GET /api/v1/admin/analysis-profiles/{id} — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- PUT /api/v1/admin/analysis-profiles/{id} — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- GET /api/v1/admin/nhr-clauses — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- POST /api/v1/admin/nhr-clauses — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- GET /api/v1/admin/nhr-clauses/{id} — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`
- PUT /api/v1/admin/nhr-clauses/{id} — Stage 4: the endpoint no longer allows anonymous access and now only accepts `bearerAuth`

## Stage 5: remove the test-only BATCH probe from the contract

Stage 4's generated contract accidentally included the test-only
`BatchProbeController` at `/api/v1/batch/probe`, which was never a production
endpoint. Stage 5 replaces it with the real `/api/v1/batch/documents` API, so
the probe path is removed from the committed contract.

- POST /api/v1/batch/probe — Stage 5 removes a test-only OpenAPI stand-in that was never deployed; API path removed without deprecation
