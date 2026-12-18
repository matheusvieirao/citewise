# Citewise corpus tool

Python 3.12 command-line tool for Stage 9. It has two jobs:

1. **Generate** a deterministic synthetic corpus: 46 fictional Northwind
   documents with injected, known errors plus `ground_truth.json` containing
   the expected rule code and exact end-exclusive offsets for every finding.
2. **Evaluate** the running Citewise API against that truth and report
   per-rule precision and recall. The only quality metrics quoted in the root
   README are the measured results of this command on this synthetic corpus.

It uses only the Python standard library at runtime; `pytest` and `ruff` are
the development dependencies.

## Setup

Requires Python 3.12+.

```bash
cd tools/corpus
python -m venv .venv
# PowerShell: .\.venv\Scripts\Activate.ps1
# bash:       source .venv/bin/activate
python -m pip install -r requirements.txt
```

## Generate the corpus

```bash
python -m citewise_corpus generate
python -m citewise_corpus generate --check   # exit 1 if committed files are stale
```

This writes:

- `generated/documents.json` — document ids and WEB submission requests;
- `generated/ground_truth.json` — per-document expected `ruleCode`, `start`,
  `end`.

The corpus is committed because the generator is deterministic. Its 46
documents contain 60 expected findings:

- **6 negative controls**: one clean document per type plus three valid
  near-misses (valid CPF, valid alphanumeric CNPJ, valid word date).
- **32 single-rule documents**: four documented injections for each of the
  eight rule codes (the header case includes one document with both a property
  and a period mismatch).
- **8 multi-error documents**: two or more injected errors per document,
  including multiple occurrences of the same rule.

Rule code coverage and counts are asserted in `tests/test_generator.py`.
Missing-field findings are zero-width (`start == end`) at the `BODY` marker,
which is the end of the HEADER section in the full templates. All other spans
are non-empty and point into the final document text.

## Evaluate against the API

Start the local API stack from the repository root first:

```bash
docker compose up -d --wait
```

Then, in `tools/corpus` with the virtualenv active:

```bash
export CITEWISE_CORPUS_PASSWORD=analyst_local_only   # bash
# PowerShell: $env:CITEWISE_CORPUS_PASSWORD = "analyst_local_only"

python -m citewise_corpus evaluate
```

The defaults are local: API `http://localhost:8080`, issuer
`http://localhost:8081/realms/citewise`, public client `citewise-cli`, user
`analyst`, documents and truth under `generated/`. Useful options:

```bash
python -m citewise_corpus evaluate \
  --base-url http://localhost:8080 \
  --issuer http://localhost:8081/realms/citewise \
  --documents generated/documents.json \
  --ground-truth generated/ground_truth.json \
  --json-report evaluation-report.json
```

If you already have a bearer token, pass `--token` or set
`CITEWISE_CORPUS_TOKEN`; this skips the local password grant. The evaluator
calls `POST /api/v1/documents` for each document (WEB channel) and does not
delete the created reviews.

### Matching rule

A **true positive** requires the same `ruleCode` **and** exact end-exclusive
`start`/`end` span for the same document. The metric counts are multiset
based:

- one extra or duplicate prediction: false positive;
- one missed expected finding: false negative;
- same code with a wrong span: one false positive plus one false negative;
- a predicted rule not in the expected truth is reported as its own row.

`precision = TP / (TP + FP)` and `recall = TP / (TP + FN)`; the rate is `n/a`
when its denominator is zero. The console report shows every rule plus the
per-rule expected/predicted/TP/FP/FN counts and any mismatches. `--json-report`
writes the same data as JSON. There is no single overall accuracy number.

## Tests and lint

```bash
ruff check .
ruff format --check .
python -m pytest
python -m citewise_corpus generate --check
```

The 13 pytest tests cover: committed corpus matches the generator, corpus
composition and valid spans, zero-width missing-field anchors, deterministic
writing/checking, exact matching, duplicate/wrong-span false positives, missed
false negatives, unexpected rule rows, undefined rates, loading and id
consistency, a fake API client call loop, the HTTP JSON/bearer client, and the
formatted report.

## Limits

This is a synthetic-template regression benchmark, not a random or independent
sample of real documents, so the measured per-rule rates are not a claim about
production accuracy or generalisation. The same templates define the expected
spans, so they mainly detect regressions in the parser/rules and their offsets.
The generator does not call the API or network. The evaluator depends on the
local Keycloak/API stack and the fictional local-only password grant. There is
no persistent metric history, threshold gate, or CI run against a live API
(the CI job runs generation checks, lint, and unit tests).
