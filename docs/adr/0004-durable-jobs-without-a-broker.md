# ADR 0004: Durable jobs and an outbox in PostgreSQL, without a broker

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

The prompt requires asynchronous BATCH processing without a message broker.
Accepting a document must survive a process crash, concurrent workers must not
process the same job twice, failures need bounded exponential retries, and
terminal failures need an operator workflow. BATCH clients also need
idempotent submission: retrying the same HTTP request must not create a second
document or job.

## Decision

### One transaction writes the document, job, and idempotency claim

`document_reviews`, `document_jobs`, and `batch_submissions` are written in one
local PostgreSQL transaction. `document_jobs` is also the outbox row: it has
one row per document (`document_id` unique), with status `PENDING`,
`SUCCEEDED`, `DEAD_LETTERED`, or `DISCARDED`, an attempt counter,
`max_attempts`, `available_at`, error fields, and timestamps. Nothing is
published to an external broker, so there is no dual-write gap.

The idempotency claim has a unique `(client_id, idempotency_key)` constraint.
The worker accepts keys only on `/api/v1/batch/**`, which requires the
`documents:submit` scope; the client id comes from the token `azp` (or subject
fallback). The claim is inserted with `INSERT ... ON CONFLICT DO NOTHING`
before the document, using a deferred foreign key checked at commit. A
competing submission waits, then reads the winning claim. Same fingerprint
returns the original document's current state; same key with a different
fingerprint is `409 RESOURCE_CONFLICT`. A failed transaction releases the key.
The request SHA-256 stores no request body.

### Worker claim: one transaction, row lock held while processing

`DocumentJobWorker.processNextDue(now)` is one transaction:

```sql
SELECT * FROM document_jobs
WHERE status = 'PENDING' AND available_at <= :now
ORDER BY available_at, id
LIMIT 1
FOR UPDATE SKIP LOCKED
```

The job row stays locked while the parser, rules, BATCH profile, and catalog
snapshot run. Other workers skip it. `attempts` is incremented, findings and
the review outcome are written, and the transaction commits. There is no
persisted `PROCESSING` state: if the process crashes, PostgreSQL rolls the
whole transaction back, leaving the job pending for another worker. The
trade-off is a transaction held during local CPU work. If analysis ever
becomes slow or calls external I/O, split it into claim/lease plus finalize and
add a stale-lease recovery path.

### Failure, backoff, and dead letters

Analysis or decryption exceptions are caught inside the same transaction so
the attempt counter and retry schedule commit. Delay is
`min(max_backoff, initial_backoff * 2^(attempt-1))` — default initial 2 s,
maximum 1 minute. A job carries the `max_attempts` captured at intake (default
5). On exhaustion the document becomes `FAILED`, the job becomes
`DEAD_LETTERED`, and an `OPEN` row is inserted into `dead_letters` with
attempt count, exception class, bounded message, and timestamp. The dead-letter
table has no source column; the encrypted source remains on the document only
until its short TTL so an admin can potentially repair and reprocess it.

`ADMIN` endpoints list dead letters and reprocess one, reprocess many
atomically, or discard with a required reason. Reprocess resets attempts and
`available_at` and changes the dead letter to `REPROCESSED`; discard changes it
to `DISCARDED`, wipes the encrypted source, and is terminal. An operation on a
non-open letter is a conflict, not a silent no-op.

### Reconciliation is a recorded, idempotent safety net

`ReconciliationService` is scheduled separately from the worker. Within the
configured window (default 60 s), it finds BATCH documents still `RECEIVED` or
`PROCESSING` older than the cutoff, locking candidate document rows with
`FOR UPDATE SKIP LOCKED`. A missing job is created with attempts zero; an
existing job — including a pending retry with future `available_at` — is left
alone and counted as skipped. Thus a repeated pass cannot duplicate a job or
reset a retry. Every pass records scanned/re-enqueued/skipped counts in
`reconciliation_runs` and one `reconciliation_actions` row per re-enqueued
document. Reconciliation does not automatically reopen dead letters or repair
arbitrary inconsistent terminal states.

The scheduler is enabled by default through `citewise.batch.scheduling-enabled`;
tests set it to false and call the worker/reconciler directly. Multiple app
instances are safe because PostgreSQL does the arbitration; no separate worker
binary or broker is needed.

## Consequences

- A crash before commit leaves a pending job; a crash after commit leaves a
  completed review. There is no lost or doubled job in either case.
- Duplicate BATCH submissions with the same key are tested concurrently and
  create exactly one document and one job. Concurrent workers are tested with
  multiple threads and every job has exactly one attempt.
- Idempotency claims stay forever in this stage. There is no automatic cleanup
  or global unique namespace; they are scoped to one machine client.
- Retry timing can delay recovery after a transient fault by up to the maximum
  backoff. Dead letters are not auto-reprocessed; an operator decides.
- Job and reconciliation rows grow with usage. This stage records them without
  an archive or admin listing UI; an operator can query PostgreSQL/logs.
