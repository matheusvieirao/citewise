# Analysis profile and rule matrix

<!-- GENERATED FILE: regenerate with CITEWISE_UPDATE_RULE_MATRIX=true. Do not edit by hand. -->

This file is rendered from the PostgreSQL analysis profiles and the registered rules.
Flyway seeds the initial rows; admins edit profile rules through /api/v1/admin/analysis-profiles.

## Rules

| Rule code | Default severity | Description |
| --- | --- | --- |
| `AMOUNT_WORDS_MISMATCH` | ERROR | Numeric amount disagrees with the amount in words that follows it. |
| `INVALID_TAX_ID` | ERROR | CPF or CNPJ fails check-digit validation, including alphanumeric CNPJ. |
| `MISSING_REQUIRED_FIELD` | ERROR | A type-specific required HEADER field is absent or blank. |
| `INVALID_DATE` | ERROR | Date is impossible or outside the HEADER reporting period. |
| `CITATION_NOT_FOUND` | ERROR | Cited NHR clause does not exist in the catalog. |
| `CITATION_REPEALED` | WARNING | Cited NHR clause is repealed; a replacement is suggested. |
| `CITATION_INCOMPLETE` | WARNING | Citation omits part of its path; up to three catalog candidates are suggested. |
| `HEADER_INCONSISTENCY` | WARNING | HEADER property or reporting period differs from SIGNATURES or request metadata. |

## Seed profiles

| Profile name | Document type | Channel | Enabled rules |
| --- | --- | --- | ---: |
| `web-lease-amendment-default` | LEASE_AMENDMENT | WEB | 8 |
| `web-expense-report-default` | EXPENSE_REPORT | WEB | 8 |
| `web-resident-notice-default` | RESIDENT_NOTICE | WEB | 8 |
| `batch-lease-amendment-default` | LEASE_AMENDMENT | BATCH | 8 |
| `batch-expense-report-default` | EXPENSE_REPORT | BATCH | 8 |
| `batch-resident-notice-default` | RESIDENT_NOTICE | BATCH | 8 |

## Matrix

| Rule code | WEB / LEASE_AMENDMENT | WEB / EXPENSE_REPORT | WEB / RESIDENT_NOTICE | BATCH / LEASE_AMENDMENT | BATCH / EXPENSE_REPORT | BATCH / RESIDENT_NOTICE |
| --- | --- | --- | --- | --- | --- | --- |
| `AMOUNT_WORDS_MISMATCH` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR |
| `INVALID_TAX_ID` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR |
| `MISSING_REQUIRED_FIELD` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR |
| `INVALID_DATE` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR |
| `CITATION_NOT_FOUND` | ERROR | ERROR | ERROR | ERROR | ERROR | ERROR |
| `CITATION_REPEALED` | WARNING | WARNING | WARNING | WARNING | WARNING | WARNING |
| `CITATION_INCOMPLETE` | WARNING | WARNING | WARNING | WARNING | WARNING | WARNING |
| `HEADER_INCONSISTENCY` | WARNING | WARNING | WARNING | WARNING | WARNING | WARNING |

`-` means the rule is disabled for that profile. `*` marks a profile severity override.
The effective severity is the override when present; otherwise it is the rule default.
