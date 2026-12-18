# ADR 0005: Short-lived encrypted source text for BATCH

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

The WEB request can hold the source only in memory because analysis completes
before the response. BATCH accepts a request and returns before analysis. The
worker may run in another process or after a restart, so an in-memory copy
alone would lose the document. The brief permits either in-memory retention or
a short-lived encrypted column wiped once analysis completes. We choose the
encrypted column only for BATCH and keep WEB purely in memory.

## Decision

`document_reviews.source_ciphertext` stores an AES-256-GCM envelope and
`source_expires_at` stores its deadline. The key is a required base64-encoded
32-byte environment value (`CITEWISE_SOURCE_ENCRYPTION_KEY`, bound through
`citewise.source-protection.encryption-key`). A missing, malformed, or
wrong-length key fails startup. A fresh 12-byte IV is generated with
`SecureRandom` for every encryption; the 128-bit GCM tag and ciphertext are
prefixed by `v1.` and the document id is authenticated as additional data
(AAD). Copying an envelope to another review therefore fails decryption.
The source SHA-256 is still stored as a non-reversible fingerprint.

The envelope exists only from intake until the earlier of successful analysis
or the configured TTL (default 30 minutes). On success the worker clears both
source columns in the same transaction that persists findings. A bounded
scheduled purge clears expired envelopes with row-level locks, and discard
clears the source immediately. Dead-letter rows never contain source text or
ciphertext. Administrator reprocess is accepted only while the encrypted
source is still present and unexpired; otherwise it returns `409` and the
client must resubmit. The worker decrypts only in memory and never puts
plaintext in jobs, dead letters, logs, or error messages.

## Trade-offs

- A database backup, WAL, or filesystem snapshot can retain old ciphertext even
  after the logical column is wiped. This is encryption-at-rest with a deletion
  boundary, not cryptographic erasure of every historical copy. Key rotation,
  a KMS/HSM, and backup policy are deployment concerns outside this portfolio
  stage.
- There is one static key from the environment. If it is lost, pending BATCH
  documents cannot be decrypted; if it leaks, ciphertext at rest is exposed.
  Every worker instance must share the same key.
- TTL expiry is a trade-off between retention and retry recovery. With the
  default 30 minutes and default retries under a minute, a healthy worker
  normally drains the job long before expiry; an outage longer than the TTL
  loses the retry input (the job eventually fails; reprocess then returns
  `409`). Clients should resubmit with a new document.
- Java strings/byte arrays are not guaranteed to be zeroized by the JVM or GC.
  We avoid logging/storing plaintext and zero the mutable byte buffers we
  control, but memory forensic guarantees are out of scope.

## Verification

`SourceTextCipherTest` covers round trip, tamper detection, wrong-document AAD,
malformed envelopes, and invalid key length. Integration tests scan every
persisted column for the raw name and tax id while the envelope exists, assert
the envelope decrypts to the original for the same document only, assert the
column is null after success, expire and purge sources through
`SourceRetentionService`, and refuse expired dead-letter reprocessing. The
existing privacy test also scans the new tables for raw request data.
