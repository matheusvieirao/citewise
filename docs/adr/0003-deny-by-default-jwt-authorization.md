# ADR 0003: Deny-by-default JWT authorization with separate roles and scopes

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

Stage 3 deliberately left the admin routes unauthenticated. Stage 4 must make
the API an OAuth2 Resource Server, distinguish people from the BATCH machine
client, and ensure a newly added controller cannot quietly become public.
There is no real identity provider in CI, so the security tests must be able to
run against the application only.

The two authority families answer different questions:

- a person's Keycloak realm role (`ANALYST` or `ADMIN`) says what that person
  may do in the web application;
- the `documents:submit` OAuth2 scope is granted to the `citewise-batch`
  confidential client for machine submission.

A user role must not itself grant a machine endpoint, and a machine token must
not reach a user endpoint.

## Decision

The server is a stateless OAuth2 Resource Server:

- `NimbusJwtDecoder` uses the configured JWK set URI and accepts RS256 only.
  The default validator requires a matching issuer and valid time claims;
  audience validation is not enabled yet.
- `KeycloakJwtAuthoritiesConverter` adds `ROLE_` authorities from
  `realm_access.roles` and delegates the standard `scope`/`scp` claims to Spring
  Security's scope converter, which produces `SCOPE_` authorities. It never
  derives one family from the other.
- The servlet session is stateless, form/basic/logout are disabled, and CSRF is
  disabled because the API does not authenticate with cookies. The request
  cache is disabled too.

`SecurityConfiguration` contains an ordered, explicit policy:

| Request | Required authority |
| --- | --- |
| `GET /actuator/health`, `/actuator/health/**` | public |
| `/v3/api-docs`, `/v3/api-docs/**`, `/swagger-ui.html`, `/swagger-ui/**`, `/webjars/**` | public |
| `/actuator/**` (other than health) | `ROLE_ADMIN` |
| `/api/v1/admin/**` | `ROLE_ADMIN` |
| `/api/v1/documents` and `/api/v1/documents/**` | `ROLE_ANALYST` or `ROLE_ADMIN` |
| `/api/v1/batch/**` | `SCOPE_documents:submit` only |
| everything else, including unknown routes | denied to everyone |

Spring Security handles the failure and our handlers write RFC 9457
`application/problem+json`: `401 UNAUTHENTICATED` with
`WWW-Authenticate: Bearer`, or `403 ACCESS_DENIED`. Error details never echo a
token or exception message.

## The deny-by-default proof

`EndpointAccessMatrixTest` reflects over every handler-backed endpoint from
the MVC `RequestMappingHandlerMapping` and Actuator
`WebMvcEndpointHandlerMapping`. The framework's `/error` handler is excluded
(error dispatches are internal plumbing).

For every discovered method/path:

1. a request without a token must return `401` unless the path matches the
   explicit health/OpenAPI allow-list;
2. a wrong principal must return `403`: the machine scope against a user
   endpoint, an analyst or machine scope against an admin endpoint, and an
   analyst or admin role against the BATCH prefix.

The test derives the expected tier from the path. A newly discovered endpoint
outside the classified prefixes fails the test with an "Unclassified endpoint"
error. An endpoint added under an existing prefix is still probed by both
tests. `SecurityAccessIntegrationTest` covers the matching positive grants,
including `ADMIN` on both web and admin routes.

At the time of the Stage 4 decision a test-only `BatchProbeController` proved
the reserved prefix. Stage 5 removed it and added the real
`/api/v1/batch/documents` API under the same scope-only rule; the endpoint
matrix now probes those production handlers. The real `citewise-batch` token
from the imported realm has the scope but no realm roles, and Keycloak refuses
to grant `documents:submit` to user clients.

No IdP is required in CI. The tests use Spring Security's mock JWT support for
the request-level matrix; a unit test exercises the claim converter directly.
The local realm export and Compose service are integration fixtures.

## Contract impact

The OpenAPI document now declares the `bearerAuth` HTTP bearer scheme and a
global security requirement. Making authentication mandatory on the ten
existing operations is an intentional breaking contract change. CI keeps
`oasdiff breaking --fail-on ERR`, with a reviewed per-operation exception in
`docs/openapi-err-ignore.md`. Any other breaking change still fails; once this
change is merged the exception file no longer matches a real diff and can be
removed in a later cleanup.

## Consequences

- A new endpoint needs an explicit security rule and an entry in the endpoint
  matrix taxonomy; forgetting either fails the build.
- With no explicit rule, an unknown API route is `401` without a token or
  `403` for a token that has no matching access rule, not `404`. Resource-level
  `404`s (for example an unknown document id) are unchanged for authorised
  callers.
- User and machine access remain independent: roles come only from
  `realm_access.roles`, scopes only from `scope`/`scp`. A token deliberately
  granted both could satisfy both rules; Keycloak's local client assignments
  prevent that for the provided clients.
- Roles are read at token issuance. Revoking a role affects the next token
  refresh, and there is no token revocation or introspection hook.
- Audience validation is intentionally deferred; add it before accepting tokens
  from more than one resource audience.
- Future operations endpoints must live under `/api/v1/admin/**` to inherit the
  `ADMIN` role rule; a different prefix requires a new explicit policy.
