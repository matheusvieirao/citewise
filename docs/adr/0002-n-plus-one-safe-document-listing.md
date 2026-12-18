# ADR 0002: Bounded-query document listing and an N+1 guard

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

The review history (`GET /api/v1/documents`) returns each document together
with its findings and severity counts. A straightforward JPA page loads the
documents with `findAll(Pageable)` and then queries
`document_findings` for each document to build the response. That is a
classic N+1: a page of five reviews took six SQL statements in the guard scenario
instead of a bounded number.

Fetching the findings collection with a join in the paginated query is not an
acceptable fix: Hibernate warns `HHH90003004`, may duplicate rows, and tempts
in-memory pagination.

## Decision

The listing performs a fixed sequence of queries:

1. count all reviews;
2. select only the ordered page of review IDs (`order by submitted_at desc, id desc`
   with `limit`/`offset` in Hibernate);
3. load those review rows with one `findAllById`;
4. load all findings for those IDs with one `in` query.

Findings are grouped by document in memory and ordered by their persisted
`position`. Severity counts are derived from those rows. The page order is
restored from the IDs from step 2, because `in` queries do not preserve it.
Empty pages avoid per-document work. The index
`idx_document_reviews_history (submitted_at DESC, id DESC)` backs the ordering.

`DocumentListingNPlusOneTest` seeds five reviews with findings, clears the
Hibernate statistics, calls the service, and asserts `prepareStatementCount <= 4`.
It is a guard, not a benchmark: the first commit (`test(persistence): expose
N+1 in document listing`) failed with `6` statements; the following fix commit
(`perf(persistence): eliminate N+1 in document listing`) made it pass.

## Consequences

- Query count does not grow with page size.
- No collection is join-fetched for pagination; count, ordering, and fetching
  are explicit.
- The response is assembled with four statements instead of one joined query.
  For a small page and a monolith, predictable bounded work is the better
  trade-off.
- Offset pagination is used. Keyset pagination can replace it later without
  changing the public page shape, but the current UI only needs ordinary page
  navigation.
- Any future listing filters should keep this test shape: count first, page
  IDs in final order, then batch fetch. Adding a per-document query or a
  collection join requires revisiting this ADR and the guard.
