# ADR 0009: Synthetic corpus and exact-span per-rule evaluation

- **Status:** Accepted
- **Date:** 2026-12-18
- **Decision owner:** Project owner

## Context

Stage 9 asks for a Python 3.12 tool that generates synthetic documents with
known injected errors and a ground-truth JSON, and an `evaluate` command that
calls the API and reports per-rule precision and recall. Those measured
precision/recall values are the only metrics the README may quote, together
with the command used. There is no real client corpus and no claim of
representative production data.

## Decision

### Deterministic templates with explicit injections

`tools/corpus/citewise_corpus/generator.py` starts from clean HEADER/BODY/
SIGNATURES documents for `LEASE_AMENDMENT`, `EXPENSE_REPORT`, and
`RESIDENT_NOTICE`. It applies named mutations: wrong amount in words, invalid
CPF/CNPJ (including alphanumeric CNPJ), removed required fields, impossible or
out-of-period dates, unknown/repealed/incomplete citations, and metadata
property/period mismatches. It always writes two deterministic JSON files:
`documents.json` and `ground_truth.json`.

The committed corpus has 46 documents and 60 expected findings:

- 6 negative controls (3 clean and 3 valid near-misses);
- 32 single-rule documents, 4 per rule;
- 8 multi-error documents, including multiple findings of the same code.

Ground-truth spans are resolved against the *final* text after all injections,
not copied from intermediate offsets. Missing-required-field findings have a
zero-length span at the end of the HEADER section (`BODY` marker in the full
templates). Names, emails, addresses, tax numbers, and documents are
fictional; no network is needed to generate.

### Exact rule-code and exact-span multiset scoring

An API finding is a true positive only when `ruleCode`, `start`, and `end` all
match one expected finding in the same document. For each rule across the
corpus, expected and predicted occurrences are counted as multisets:

- extra or duplicate predictions are false positives;
- missed expected findings are false negatives;
- a right code with a wrong span produces one false positive and one false
  negative;
- a predicted code absent from the expected truth gets its own row.

`precision = TP / (TP + FP)`, `recall = TP / (TP + FN)`; a rate whose
denominator is zero is shown as `n/a`. The report has per-rule rows plus
TP/FP/FN counts and mismatch details; it intentionally has no single overall
accuracy number, so it cannot be used to claim general quality. The console
table is the primary output; `--json-report` writes the same structure.

### Invocation and CI split

`python -m citewise_corpus evaluate` uses the local Keycloak password grant
through the public `citewise-cli` client by default (the local-only fictional
password can be supplied via `--password` or `CITEWISE_CORPUS_PASSWORD`), or
accepts a bearer token via `--token`/`CITEWISE_CORPUS_TOKEN`. It posts each
document to the WEB endpoint at the configured base URL (default
`http://localhost:8080`) and collects findings without deleting the created
reviews. The tool requires Python's standard library only at runtime;
`pytest==9.2.0` and `ruff==0.17.8` are dev dependencies.

CI does **not** call a live API in the corpus job. It runs `ruff check`,
`ruff format --check`, `python -m citewise_corpus generate --check`, and
`python -m pytest`. The checked-in generated files must match the generator;
the test suite verifies corpus composition, valid spans, scoring edge cases,
input validation, report formatting, and the HTTP JSON/bearer client with a
fake `urlopen`. The measured table in the root README was obtained from a
separate local run against the real Compose stack; the command is printed with
it.

## Consequences and limits

- The corpus is a deterministic template regression benchmark, **not** a
  random sample of real documents. Its per-rule rates are only for that corpus
  and must not be presented as production accuracy or generalisation. The same
  template authors wrote both the injection and expected span, so the main
  risk is regressions, not overfitting in the ML sense.
- Exact-span matching is stricter than code-only matching and rewards correct
  locations. It also means a generator bug or template change can lower the
  table; regenerate and re-run both commands after rule or template changes.
- Metrics can change whenever rules, catalog/profile data, or the corpus
  change. Re-run the same evaluate command and update the README table with
  the new command output; do not quote any other quality metric.
- The evaluator adds synthetic WEB reviews to the local database, uses the
  local-only password grant (unless a token is supplied), and has no persisted
  metric history, threshold gate, or real deployment. CI checks tooling and
  corpus freshness, not live-API metric values.
