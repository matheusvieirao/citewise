# Reviewed OpenAPI breaking-change exceptions

The CI runs `oasdiff breaking` against the main branch. Adding the Stage 4
OAuth2 Resource Server deliberately makes authentication mandatory on every
existing business endpoint. These ten per-operation entries are the complete
reviewed exception for that one change. Any other breaking change still fails.

The public health and OpenAPI documentation endpoints remain anonymous and are
not listed here.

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
