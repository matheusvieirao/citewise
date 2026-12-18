"""Deterministic synthetic Citewise corpus with exact-offset ground truth.

The generator starts from clean documents for all three document types, injects
known errors, and records the expected finding rule and span. Spans are resolved
against the final text, so later text edits cannot silently shift the truth.
"""

from __future__ import annotations

import copy
import json
import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

RULE_CODES = (
    "AMOUNT_WORDS_MISMATCH",
    "INVALID_TAX_ID",
    "MISSING_REQUIRED_FIELD",
    "INVALID_DATE",
    "CITATION_NOT_FOUND",
    "CITATION_REPEALED",
    "CITATION_INCOMPLETE",
    "HEADER_INCONSISTENCY",
)

BASE_TEXTS: dict[str, str] = {
    "LEASE_AMENDMENT": "\n".join(
        [
            "HEADER",
            "Property: Northwind Residences - Maple Court",
            "Reporting Period: 2026-01-01 to 2026-01-31",
            "Document Date: 2026-01-15",
            "Tenant: Jordan Example",
            "Unit: B-204",
            "Effective Date: 2026-01-20",
            "",
            "BODY",
            "The monthly rent is $ 1,250.00 (one thousand two hundred fifty dollars and 00/100).",
            "This fictional amendment is governed by NHR Art. 12, §3, item II.",
            "",
            "SIGNATURES",
            "Property: Northwind Residences - Maple Court",
            "Reporting Period: 2026-01-01 to 2026-01-31",
        ]
    ),
    "EXPENSE_REPORT": "\n".join(
        [
            "HEADER",
            "Property: Northwind Residences - Cedar Heights",
            "Reporting Period: 2026-02-01 to 2026-02-28",
            "Document Date: 2026-02-20",
            "Submitted By: Jordan Example",
            "Expense Category: Maintenance",
            "Total Amount: $ 85.50 (eighty-five dollars and 50/100)",
            "",
            "BODY",
            "An expense of $ 85.50 (eighty-five dollars and 50/100) was incurred for a fictional repair",
            "under NHR Art. 5, §1, item I.",
            "",
            "SIGNATURES",
            "Property: Northwind Residences - Cedar Heights",
            "Reporting Period: 2026-02-01 to 2026-02-28",
        ]
    ),
    "RESIDENT_NOTICE": "\n".join(
        [
            "HEADER",
            "Property: Northwind Residences - Pine Terrace",
            "Reporting Period: 2026-03-01 to 2026-03-31",
            "Document Date: 2026-03-14",
            "Recipient: Jordan Example",
            "Unit: C-301",
            "Notice Type: Inspection Notice",
            "",
            "BODY",
            "This fictional notice explains an inspection and refers to NHR Art. 30, §1.",
            "",
            "SIGNATURES",
            "Property: Northwind Residences - Pine Terrace",
            "Reporting Period: 2026-03-01 to 2026-03-31",
        ]
    ),
}

BASE_METADATA: dict[str, dict[str, Any]] = {
    "LEASE_AMENDMENT": {
        "propertyName": "Northwind Residences - Maple Court",
        "reportingPeriod": {"start": "2026-01-01", "end": "2026-01-31"},
    },
    "EXPENSE_REPORT": {
        "propertyName": "Northwind Residences - Cedar Heights",
        "reportingPeriod": {"start": "2026-02-01", "end": "2026-02-28"},
    },
    "RESIDENT_NOTICE": {
        "propertyName": "Northwind Residences - Pine Terrace",
        "reportingPeriod": {"start": "2026-03-01", "end": "2026-03-31"},
    },
}

BASE_CITATIONS: dict[str, str] = {
    "LEASE_AMENDMENT": "NHR Art. 12, §3, item II",
    "EXPENSE_REPORT": "NHR Art. 5, §1, item I",
    "RESIDENT_NOTICE": "NHR Art. 30, §1",
}

_SLUGS = {
    "LEASE_AMENDMENT": "lease",
    "EXPENSE_REPORT": "expense",
    "RESIDENT_NOTICE": "resident",
}
_BODY_MARKER = "\n\nSIGNATURES\n"


@dataclass(frozen=True)
class ExpectedRef:
    rule_code: str
    needle: str
    occurrence: int = 1
    zero_width: bool = False


@dataclass
class _Case:
    id: str
    request: dict[str, Any]
    expected_refs: list[ExpectedRef] = field(default_factory=list)


class _Builder:
    def __init__(self, case_id: str, document_type: str) -> None:
        self.case = _Case(
            id=case_id,
            request={
                "documentType": document_type,
                "text": BASE_TEXTS[document_type],
                "metadata": copy.deepcopy(BASE_METADATA[document_type]),
            },
        )

    @property
    def text(self) -> str:
        return self.case.request["text"]

    def append_body(self, sentence: str) -> None:
        if self.text.count(_BODY_MARKER) != 1:
            raise ValueError(f"{self.case.id}: BODY/SIGNATURES boundary is not unique")
        split = self.text.index(_BODY_MARKER)
        self.case.request["text"] = f"{self.text[:split]}\n{sentence}{self.text[split:]}"

    def add_amount_mismatch(self, amount_phrase: str) -> None:
        self.case.expected_refs.append(ExpectedRef("AMOUNT_WORDS_MISMATCH", amount_phrase))
        self.append_body(f"A separate line item is {amount_phrase}.")

    def add_invalid_tax_id(self, tax_id: str, label: str) -> None:
        self.case.expected_refs.append(ExpectedRef("INVALID_TAX_ID", tax_id))
        self.append_body(f"The filing also cites {label} {tax_id}.")

    def add_invalid_date(self, date_text: str) -> None:
        self.case.expected_refs.append(ExpectedRef("INVALID_DATE", date_text))
        self.append_body(f"A follow-up date is {date_text}.")

    def remove_required_field(self, label: str) -> None:
        pattern = re.compile(rf"(?m)^{re.escape(label)}:.*\n")
        matches = pattern.findall(self.text)
        if len(matches) != 1:
            raise ValueError(f"{self.case.id}: expected one {label!r} line, found {len(matches)}")
        self.case.request["text"] = pattern.sub("", self.text, count=1)
        self.case.expected_refs.append(
            ExpectedRef("MISSING_REQUIRED_FIELD", "BODY", occurrence=1, zero_width=True)
        )

    def replace_citation(self, new_citation: str, rule_code: str) -> None:
        document_type = self.case.request["documentType"]
        original = BASE_CITATIONS[document_type]
        if self.text.count(original) != 1:
            raise ValueError(f"{self.case.id}: base citation is not unique")
        self.case.request["text"] = self.text.replace(original, new_citation, 1)
        self.case.expected_refs.append(ExpectedRef(rule_code, new_citation))

    def set_metadata_property_mismatch(self) -> None:
        metadata = self.case.request["metadata"]
        metadata["propertyName"] = f"{metadata['propertyName']} - Annex B"
        self.case.expected_refs.append(
            ExpectedRef(
                "HEADER_INCONSISTENCY", BASE_METADATA[self.case.request["documentType"]]["propertyName"], 1
            )
        )

    def set_metadata_period_mismatch(self) -> None:
        metadata = self.case.request["metadata"]
        original = metadata["reportingPeriod"]
        metadata["reportingPeriod"] = {"start": "2026-12-01", "end": "2026-12-31"}
        self.case.expected_refs.append(
            ExpectedRef(
                "HEADER_INCONSISTENCY",
                f"{original['start']} to {original['end']}",
                occurrence=1,
            )
        )


def _builder(case_id: str, document_type: str) -> _Builder:
    return _Builder(case_id, document_type)


def _build_cases() -> list[_Case]:
    cases: list[_Case] = []

    # Clean controls: three types with no injected error and matching metadata.
    for document_type, slug in _SLUGS.items():
        cases.append(_builder(f"clean-{slug}", document_type).case)

    # Near misses: valid values that look like errors must not become findings.
    valid_cpf = _builder("near-valid-cpf-lease", "LEASE_AMENDMENT")
    valid_cpf.append_body("The tenant's fictional CPF is 529.982.247-25 and it is valid.")
    cases.append(valid_cpf.case)

    valid_cnpj = _builder("near-valid-cnpj-expense", "EXPENSE_REPORT")
    valid_cnpj.append_body("The vendor CNPJ 12.ABC.345/01DE-35 is fictional and valid.")
    cases.append(valid_cnpj.case)

    valid_date = _builder("near-valid-date-resident", "RESIDENT_NOTICE")
    valid_date.append_body("A valid follow-up date is 15 March 2026.")
    cases.append(valid_date.case)

    # One documented injection per single-rule case.
    amount_cases = [
        (
            "single-amount-lease-01",
            "LEASE_AMENDMENT",
            "$ 1,250.00 (one thousand two hundred forty dollars and 00/100)",
        ),
        ("single-amount-expense-01", "EXPENSE_REPORT", "$ 85.50 (eighty-five dollars and 51/100)"),
        ("single-amount-resident-01", "RESIDENT_NOTICE", "$ 12.34 (twelve dollars and 43/100)"),
        ("single-amount-lease-02", "LEASE_AMENDMENT", "$ 100.00 (one hundred dollars and 01/100)"),
    ]
    for case_id, document_type, amount in amount_cases:
        builder = _builder(case_id, document_type)
        builder.add_amount_mismatch(amount)
        cases.append(builder.case)

    tax_cases = [
        ("single-tax-lease-01", "LEASE_AMENDMENT", "529.982.247-24", "CPF"),
        ("single-tax-expense-01", "EXPENSE_REPORT", "11.222.333/0001-80", "CNPJ"),
        ("single-tax-resident-01", "RESIDENT_NOTICE", "12.ABC.345/01DE-36", "CNPJ"),
        ("single-tax-lease-02", "LEASE_AMENDMENT", "11.111.111/1111-11", "CNPJ"),
    ]
    for case_id, document_type, tax_id, label in tax_cases:
        builder = _builder(case_id, document_type)
        builder.add_invalid_tax_id(tax_id, label)
        cases.append(builder.case)

    missing_cases = [
        ("single-missing-lease-tenant", "LEASE_AMENDMENT", "Tenant"),
        ("single-missing-expense-submitter", "EXPENSE_REPORT", "Submitted By"),
        ("single-missing-resident-notice-type", "RESIDENT_NOTICE", "Notice Type"),
        ("single-missing-expense-category", "EXPENSE_REPORT", "Expense Category"),
    ]
    for case_id, document_type, label in missing_cases:
        builder = _builder(case_id, document_type)
        builder.remove_required_field(label)
        cases.append(builder.case)

    date_cases = [
        ("single-date-lease-impossible", "LEASE_AMENDMENT", "2026-02-30"),
        ("single-date-expense-outside", "EXPENSE_REPORT", "2026-03-15"),
        ("single-date-resident-outside", "RESIDENT_NOTICE", "2026-04-01"),
        ("single-date-lease-words", "LEASE_AMENDMENT", "29 February 2026"),
    ]
    for case_id, document_type, date_text in date_cases:
        builder = _builder(case_id, document_type)
        builder.add_invalid_date(date_text)
        cases.append(builder.case)

    not_found_cases = [
        ("single-citation-not-found-lease-01", "LEASE_AMENDMENT", "NHR Art. 99, §2, item IV"),
        ("single-citation-not-found-expense-01", "EXPENSE_REPORT", "NHR Art. 77, §1, item I"),
        ("single-citation-not-found-resident-01", "RESIDENT_NOTICE", "NHR Art. 88, §1, item I"),
        ("single-citation-not-found-lease-02", "LEASE_AMENDMENT", "NHR Art. 55, §3, item II"),
    ]
    for case_id, document_type, citation in not_found_cases:
        builder = _builder(case_id, document_type)
        builder.replace_citation(citation, "CITATION_NOT_FOUND")
        cases.append(builder.case)

    repealed_cases = [
        ("single-citation-repealed-lease-01", "LEASE_AMENDMENT", "NHR Art. 22, §3, item II"),
        ("single-citation-repealed-expense-01", "EXPENSE_REPORT", "NHR Art. 13, §2, item IV"),
        ("single-citation-repealed-resident-01", "RESIDENT_NOTICE", "NHR Art. 15, §4, item II"),
        ("single-citation-repealed-lease-02", "LEASE_AMENDMENT", "NHR Art. 41, §2, item II"),
    ]
    for case_id, document_type, citation in repealed_cases:
        builder = _builder(case_id, document_type)
        builder.replace_citation(citation, "CITATION_REPEALED")
        cases.append(builder.case)

    incomplete_cases = [
        ("single-citation-incomplete-lease-01", "LEASE_AMENDMENT", "§3, item II"),
        ("single-citation-incomplete-expense-01", "EXPENSE_REPORT", "§3"),
        ("single-citation-incomplete-resident-01", "RESIDENT_NOTICE", "NHR Art. 12, §3"),
        ("single-citation-incomplete-lease-02", "LEASE_AMENDMENT", "§3, item I"),
    ]
    for case_id, document_type, fragment in incomplete_cases:
        builder = _builder(case_id, document_type)
        builder.replace_citation(fragment, "CITATION_INCOMPLETE")
        cases.append(builder.case)

    header_cases: list[tuple[str, str, bool, bool]] = [
        ("single-header-lease-property", "LEASE_AMENDMENT", True, False),
        ("single-header-expense-period", "EXPENSE_REPORT", False, True),
        ("single-header-resident-property", "RESIDENT_NOTICE", True, False),
        ("single-header-lease-both", "LEASE_AMENDMENT", True, True),
    ]
    for case_id, document_type, property_mismatch, period_mismatch in header_cases:
        builder = _builder(case_id, document_type)
        if property_mismatch:
            builder.set_metadata_property_mismatch()
        if period_mismatch:
            builder.set_metadata_period_mismatch()
        cases.append(builder.case)

    # Multi-error documents exercise multiple codes and, in one case, two findings
    # of the same code, all against the same final text snapshot.
    builder = _builder("multi-lease-01", "LEASE_AMENDMENT")
    builder.add_invalid_tax_id("123.456.789-00", "CPF")
    builder.replace_citation("NHR Art. 99, §2, item IV", "CITATION_NOT_FOUND")
    builder.set_metadata_property_mismatch()
    cases.append(builder.case)

    builder = _builder("multi-expense-01", "EXPENSE_REPORT")
    builder.add_amount_mismatch("$ 85.50 (eighty-five dollars and 51/100)")
    builder.add_invalid_date("2026-03-15")
    builder.remove_required_field("Expense Category")
    cases.append(builder.case)

    builder = _builder("multi-resident-01", "RESIDENT_NOTICE")
    builder.replace_citation("NHR Art. 22, §3, item II", "CITATION_REPEALED")
    builder.add_invalid_tax_id("111.111.111-11", "CPF")
    builder.set_metadata_period_mismatch()
    cases.append(builder.case)

    builder = _builder("multi-lease-02", "LEASE_AMENDMENT")
    builder.add_invalid_date("2026-02-30")
    builder.replace_citation("§3, item II", "CITATION_INCOMPLETE")
    builder.remove_required_field("Tenant")
    cases.append(builder.case)

    builder = _builder("multi-expense-02", "EXPENSE_REPORT")
    builder.replace_citation("NHR Art. 77, §1, item I", "CITATION_NOT_FOUND")
    builder.add_amount_mismatch("$ 12.34 (twelve dollars and 43/100)")
    builder.set_metadata_property_mismatch()
    builder.set_metadata_period_mismatch()
    cases.append(builder.case)

    builder = _builder("multi-resident-02", "RESIDENT_NOTICE")
    builder.remove_required_field("Notice Type")
    builder.add_invalid_date("2026-02-30")
    builder.replace_citation("§3", "CITATION_INCOMPLETE")
    cases.append(builder.case)

    builder = _builder("multi-lease-03", "LEASE_AMENDMENT")
    builder.add_amount_mismatch("$ 1,250.00 (one thousand two hundred forty dollars and 00/100)")
    builder.add_invalid_date("2026-04-15")
    builder.replace_citation("NHR Art. 22, §3, item II", "CITATION_REPEALED")
    builder.remove_required_field("Effective Date")
    cases.append(builder.case)

    builder = _builder("multi-resident-03", "RESIDENT_NOTICE")
    builder.add_amount_mismatch("$ 12.34 (twelve dollars and 43/100)")
    builder.add_invalid_date("2026-04-01")
    builder.replace_citation("NHR Art. 88, §1, item I", "CITATION_NOT_FOUND")
    builder.set_metadata_property_mismatch()
    cases.append(builder.case)

    return cases


def _find_nth(text: str, needle: str, occurrence: int) -> int:
    if not needle:
        raise ValueError("Expected finding needle must not be empty")
    if occurrence < 1:
        raise ValueError("occurence must start at 1")
    search_from = 0
    found = -1
    for _ in range(occurrence):
        found = text.find(needle, search_from)
        if found < 0:
            raise ValueError(f"Expected needle {needle!r} not found at occurrence {occurrence}")
        search_from = found + len(needle)
    return found


def _resolve_case(case: _Case) -> tuple[dict[str, Any], dict[str, Any]]:
    text = case.request["text"]
    expected: list[dict[str, Any]] = []
    seen: set[tuple[str, int, int]] = set()
    for ref in case.expected_refs:
        start = _find_nth(text, ref.needle, ref.occurrence)
        end = start if ref.zero_width else start + len(ref.needle)
        key = (ref.rule_code, start, end)
        if key in seen:
            raise ValueError(f"{case.id}: duplicate expected finding {key}")
        seen.add(key)
        if ref.rule_code not in RULE_CODES:
            raise ValueError(f"{case.id}: unknown rule code {ref.rule_code}")
        expected.append({"ruleCode": ref.rule_code, "start": start, "end": end})
    expected.sort(key=lambda item: (item["start"], item["end"], item["ruleCode"]))
    return (
        {"id": case.id, "request": case.request},
        {"id": case.id, "expectedFindings": expected},
    )


def build_corpus() -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Return ``(documents, ground_truth_documents)`` for the fixed synthetic corpus."""
    documents: list[dict[str, Any]] = []
    ground_truth: list[dict[str, Any]] = []
    seen_ids: set[str] = set()
    for case in _build_cases():
        if case.id in seen_ids:
            raise ValueError(f"Duplicate document id: {case.id}")
        seen_ids.add(case.id)
        document, truth = _resolve_case(case)
        documents.append(document)
        ground_truth.append(truth)
    return documents, ground_truth


def render_corpus() -> tuple[str, str]:
    """Render the two committed JSON files deterministically."""
    documents, truth = build_corpus()
    documents_payload = {"schemaVersion": 1, "documents": documents}
    truth_payload = {"schemaVersion": 1, "documents": truth}
    return (
        json.dumps(documents_payload, ensure_ascii=False, indent=2) + "\n",
        json.dumps(truth_payload, ensure_ascii=False, indent=2) + "\n",
    )


def write_generated(output_dir: Path, *, check: bool = False) -> bool:
    """Write the corpus or, with ``check=True``, verify its files are current.

    Returns True when files are up to date (or were written with no check).
    """
    output_dir = Path(output_dir)
    documents_text, truth_text = render_corpus()
    expected = {"documents.json": documents_text, "ground_truth.json": truth_text}
    if check:
        current = {
            name: (output_dir / name).read_text(encoding="utf-8") if (output_dir / name).exists() else None
            for name in expected
        }
        return all(current[name] == text for name, text in expected.items())
    output_dir.mkdir(parents=True, exist_ok=True)
    for name, text in expected.items():
        (output_dir / name).write_text(text, encoding="utf-8", newline="\n")
    return True
