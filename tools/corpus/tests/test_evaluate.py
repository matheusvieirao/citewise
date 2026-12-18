import json
import urllib.request
from pathlib import Path
from typing import Any

import pytest

from citewise_corpus.evaluate import (
    ApiClient,
    EvaluationError,
    EvaluationInputs,
    Prediction,
    evaluate_corpus,
    evaluate_predictions,
    format_report,
    load_inputs,
)

GENERATED_DIR = Path(__file__).resolve().parents[1] / "generated"


def _inputs(expected: dict[str, list[tuple[str, int, int]]]) -> EvaluationInputs:
    return EvaluationInputs(
        documents=tuple({"id": document_id, "request": {"text": document_id}} for document_id in expected),
        ground_truth={
            document_id: tuple(Prediction(*entry) for entry in entries)
            for document_id, entries in expected.items()
        },
    )


def _by_code(report) -> dict[str, Any]:
    return {rule.rule_code: rule for rule in report.rules}


def test_exact_code_and_span_matches_are_true_positives() -> None:
    inputs = _inputs({"d1": [("INVALID_DATE", 4, 14), ("INVALID_TAX_ID", 2, 4)]})
    predictions = {
        "d1": [
            {"code": "INVALID_DATE", "start": 4, "end": 14, "id": 7},
            {"code": "INVALID_TAX_ID", "start": 2, "end": 4, "id": 8},
        ]
    }

    report = evaluate_predictions(inputs, predictions)
    rules = _by_code(report)

    assert report.document_count == 1
    assert report.expected_count == 2
    assert report.predicted_count == 2
    assert report.mismatches == ()
    assert rules["INVALID_DATE"].precision == 1.0
    assert rules["INVALID_DATE"].recall == 1.0
    assert rules["INVALID_DATE"].true_positives == 1
    assert rules["AMOUNT_WORDS_MISMATCH"].expected == 0
    assert rules["AMOUNT_WORDS_MISMATCH"].precision is None
    assert rules["AMOUNT_WORDS_MISMATCH"].recall is None


def test_duplicate_and_wrong_span_predictions_are_false_positives() -> None:
    inputs = _inputs({"d1": [("INVALID_DATE", 1, 5)]})
    predictions = {
        "d1": [
            {"code": "INVALID_DATE", "start": 1, "end": 5},
            {"code": "INVALID_DATE", "start": 1, "end": 5},
            {"code": "INVALID_DATE", "start": 1, "end": 4},
        ]
    }

    report = evaluate_predictions(inputs, predictions)
    rule = _by_code(report)["INVALID_DATE"]

    assert (rule.expected, rule.predicted, rule.true_positives) == (1, 3, 1)
    assert (rule.false_positives, rule.false_negatives) == (2, 0)
    assert rule.precision == pytest.approx(1 / 3)
    assert rule.recall == 1.0
    assert [mismatch.kind for mismatch in report.mismatches] == [
        "false_positive",
        "false_positive",
    ]


def test_missed_finding_and_unexpected_rules() -> None:
    inputs = _inputs({"d1": [("INVALID_TAX_ID", 10, 20)], "d2": []})
    predictions = {
        "d1": [],
        "d2": [
            {"code": "AMOUNT_WORDS_MISMATCH", "start": 0, "end": 1},
            {"code": "NOVEL_RULE", "start": 0, "end": 0},
        ],
    }

    report = evaluate_predictions(inputs, predictions)
    rules = _by_code(report)

    assert rules["INVALID_TAX_ID"].precision is None
    assert rules["INVALID_TAX_ID"].recall == 0.0
    assert rules["INVALID_TAX_ID"].false_negatives == 1
    assert rules["AMOUNT_WORDS_MISMATCH"].precision == 0.0
    assert rules["AMOUNT_WORDS_MISMATCH"].recall is None
    assert rules["NOVEL_RULE"].predicted == 1
    assert {mismatch.kind for mismatch in report.mismatches} == {
        "false_negative",
        "false_positive",
    }


def test_generated_corpus_loads_with_matching_document_ids() -> None:
    inputs = load_inputs(GENERATED_DIR / "documents.json", GENERATED_DIR / "ground_truth.json")
    assert len(inputs.documents) == 46
    assert sum(len(expected) for expected in inputs.ground_truth.values()) == 60


def test_evaluate_corpus_calls_client_for_every_document() -> None:
    class FakeClient:
        def __init__(self) -> None:
            self.requests: list[dict[str, Any]] = []

        def analyze(self, request: dict[str, Any]) -> list[dict[str, Any]]:
            self.requests.append(request)
            return [{"code": "INVALID_DATE", "start": 0, "end": 1}] if request["text"] == "d1" else []

    inputs = _inputs({"d1": [("INVALID_DATE", 0, 1)], "d2": []})
    client = FakeClient()
    report = evaluate_corpus(inputs, client)

    assert len(client.requests) == 2
    assert report.expected_count == 1
    assert _by_code(report)["INVALID_DATE"].precision == 1.0
    assert _by_code(report)["INVALID_DATE"].recall == 1.0
    assert report.mismatches == ()


def test_load_inputs_rejects_missing_or_mismatched_truth(tmp_path: Path) -> None:
    with pytest.raises(EvaluationError):
        load_inputs(tmp_path / "missing.json", tmp_path / "also-missing.json")

    documents = {"schemaVersion": 1, "documents": [{"id": "d1", "request": {}}]}
    truth = {"schemaVersion": 1, "documents": []}
    (tmp_path / "documents.json").write_text(json.dumps(documents), encoding="utf-8")
    (tmp_path / "ground_truth.json").write_text(json.dumps(truth), encoding="utf-8")
    with pytest.raises(EvaluationError, match="ids differ"):
        load_inputs(tmp_path / "documents.json", tmp_path / "ground_truth.json")


def test_format_report_prints_every_rule_and_undefined_rates() -> None:
    report = evaluate_predictions(_inputs({"d1": [("INVALID_DATE", 0, 1)]}), {"d1": []})
    output = format_report(report)

    for rule in [
        "AMOUNT_WORDS_MISMATCH",
        "INVALID_TAX_ID",
        "MISSING_REQUIRED_FIELD",
        "INVALID_DATE",
        "CITATION_NOT_FOUND",
        "CITATION_REPEALED",
        "CITATION_INCOMPLETE",
        "HEADER_INCONSISTENCY",
    ]:
        assert rule in output
    assert "n/a" in output
    assert "documents=1 expectedFindings=1 predictedFindings=0" in output
    assert "mismatches=1" in output


def test_api_client_posts_json_with_bearer_and_returns_findings(monkeypatch: pytest.MonkeyPatch) -> None:
    captured: dict[str, Any] = {}

    class FakeResponse:
        status = 201

        def __enter__(self) -> "FakeResponse":
            return self

        def __exit__(self, *args: object) -> bool:
            return False

        def read(self) -> bytes:
            return json.dumps({"findings": [{"code": "INVALID_DATE", "start": 2, "end": 12}]}).encode()

    def fake_urlopen(request: urllib.request.Request, timeout: float = 0) -> FakeResponse:
        captured["url"] = request.full_url
        captured["method"] = request.method
        captured["authorization"] = request.get_header("Authorization")
        captured["body"] = json.loads(request.data.decode("utf-8"))
        captured["timeout"] = timeout
        return FakeResponse()

    monkeypatch.setattr(urllib.request, "urlopen", fake_urlopen)
    client = ApiClient("http://localhost:8080/", "local-token", 12.5)
    findings = client.analyze({"documentType": "RESIDENT_NOTICE", "text": "hello"})

    assert captured == {
        "url": "http://localhost:8080/api/v1/documents",
        "method": "POST",
        "authorization": "Bearer local-token",
        "body": {"documentType": "RESIDENT_NOTICE", "text": "hello"},
        "timeout": 12.5,
    }
    assert findings == [{"code": "INVALID_DATE", "start": 2, "end": 12}]
