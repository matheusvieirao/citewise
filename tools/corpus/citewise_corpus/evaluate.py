"""Call the Citewise API and calculate per-rule precision and recall.

A prediction is a true positive only when its rule code and exact end-exclusive
(start, end) span match an expected finding for the same document. Duplicate
predictions are counted as false positives; a missed expected finding is a false
negative. This makes the evaluator sensitive to both missed errors and wrong
locations, not just to finding counts.
"""

from __future__ import annotations

import json
import urllib.error
import urllib.parse
import urllib.request
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Protocol

from citewise_corpus.generator import RULE_CODES

MATCHING_DESCRIPTION = "same ruleCode and exact end-exclusive start/end span"


class EvaluationError(RuntimeError):
    """Raised when inputs cannot be loaded or the API cannot be evaluated."""


class AnalysisClient(Protocol):
    def analyze(self, request: dict[str, Any]) -> list[dict[str, Any]]: ...


@dataclass(frozen=True)
class Prediction:
    rule_code: str
    start: int
    end: int


@dataclass(frozen=True)
class RuleMetrics:
    rule_code: str
    expected: int
    predicted: int
    true_positives: int
    false_positives: int
    false_negatives: int

    @property
    def precision(self) -> float | None:
        return None if self.predicted == 0 else self.true_positives / self.predicted

    @property
    def recall(self) -> float | None:
        return None if self.expected == 0 else self.true_positives / self.expected

    def to_dict(self) -> dict[str, Any]:
        return {
            "ruleCode": self.rule_code,
            "expected": self.expected,
            "predicted": self.predicted,
            "truePositives": self.true_positives,
            "falsePositives": self.false_positives,
            "falseNegatives": self.false_negatives,
            "precision": self.precision,
            "recall": self.recall,
        }


@dataclass(frozen=True)
class Mismatch:
    document_id: str
    rule_code: str
    start: int
    end: int
    kind: str  # "false_positive" or "false_negative"

    def to_dict(self) -> dict[str, Any]:
        return {
            "documentId": self.document_id,
            "ruleCode": self.rule_code,
            "start": self.start,
            "end": self.end,
            "kind": self.kind,
        }


@dataclass(frozen=True)
class EvaluationReport:
    rules: tuple[RuleMetrics, ...]
    mismatches: tuple[Mismatch, ...]
    document_count: int
    expected_count: int
    predicted_count: int

    def to_dict(self) -> dict[str, Any]:
        return {
            "matching": MATCHING_DESCRIPTION,
            "documentCount": self.document_count,
            "expectedFindings": self.expected_count,
            "predictedFindings": self.predicted_count,
            "rules": [rule.to_dict() for rule in self.rules],
            "mismatches": [mismatch.to_dict() for mismatch in self.mismatches],
        }


@dataclass(frozen=True)
class EvaluationInputs:
    documents: tuple[dict[str, Any], ...]
    ground_truth: dict[str, tuple[Prediction, ...]]


def load_inputs(documents_path: Path, ground_truth_path: Path) -> EvaluationInputs:
    try:
        documents_payload = json.loads(Path(documents_path).read_text(encoding="utf-8"))
        truth_payload = json.loads(Path(ground_truth_path).read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise EvaluationError(f"Could not read corpus files: {exc}") from exc

    if documents_payload.get("schemaVersion") != 1 or truth_payload.get("schemaVersion") != 1:
        raise EvaluationError("Unsupported corpus schema version (expected 1)")
    documents = documents_payload.get("documents")
    truth_documents = truth_payload.get("documents")
    if not isinstance(documents, list) or not isinstance(truth_documents, list):
        raise EvaluationError("Both files must contain a 'documents' list")

    document_ids = [document.get("id") for document in documents]
    if any(not isinstance(document_id, str) or not document_id for document_id in document_ids):
        raise EvaluationError("Every document needs a non-empty string id")
    if len(set(document_ids)) != len(document_ids):
        raise EvaluationError("Document ids must be unique")

    truth_by_id: dict[str, tuple[Prediction, ...]] = {}
    for truth in truth_documents:
        document_id = truth.get("id")
        if document_id in truth_by_id:
            raise EvaluationError(f"Duplicate ground truth entry for {document_id!r}")
        expected_entries = truth.get("expectedFindings")
        if not isinstance(expected_entries, list):
            raise EvaluationError(f"Ground truth for {document_id!r} needs expectedFindings")
        expected: list[Prediction] = []
        for entry in expected_entries:
            code = entry.get("ruleCode")
            start = entry.get("start")
            end = entry.get("end")
            if code not in RULE_CODES:
                raise EvaluationError(f"Unknown rule code in ground truth: {code!r}")
            if not isinstance(start, int) or not isinstance(end, int) or start < 0 or end < start:
                raise EvaluationError(f"Invalid ground truth span for {document_id!r}: {(start, end)!r}")
            expected.append(Prediction(code, start, end))
        truth_by_id[document_id] = tuple(expected)

    if set(truth_by_id) != set(document_ids):
        missing_truth = sorted(set(document_ids) - set(truth_by_id))
        extra_truth = sorted(set(truth_by_id) - set(document_ids))
        raise EvaluationError(
            "Document ids and ground truth ids differ "
            f"(missing truth: {missing_truth}, extra truth: {extra_truth})"
        )
    return EvaluationInputs(tuple(documents), truth_by_id)


def _prediction_keys(findings: list[dict[str, Any]]) -> Counter[tuple[str, int, int]]:
    keys: Counter[tuple[str, int, int]] = Counter()
    for finding in findings:
        code = finding.get("code")
        start = finding.get("start")
        end = finding.get("end")
        if not isinstance(code, str) or not isinstance(start, int) or not isinstance(end, int):
            raise EvaluationError(f"API finding has no code/start/end: {finding!r}")
        keys[(code, start, end)] += 1
    return keys


def evaluate_predictions(
    inputs: EvaluationInputs,
    predictions_by_document: dict[str, list[dict[str, Any]]],
) -> EvaluationReport:
    expected_counter: Counter[tuple[str, int, int]] = Counter()
    predicted_counter: Counter[tuple[str, int, int]] = Counter()
    for document in inputs.documents:
        document_id = document["id"]
        if document_id not in predictions_by_document:
            raise EvaluationError(f"No predictions supplied for {document_id!r}")
        expected_counter.update(
            (prediction.rule_code, prediction.start, prediction.end)
            for prediction in inputs.ground_truth[document_id]
        )
        predicted_counter.update(_prediction_keys(predictions_by_document[document_id]))

    expected_by_document: dict[str, Counter[tuple[str, int, int]]] = {}
    predicted_by_document: dict[str, Counter[tuple[str, int, int]]] = {}
    for document in inputs.documents:
        document_id = document["id"]
        expected_by_document[document_id] = Counter(
            (prediction.rule_code, prediction.start, prediction.end)
            for prediction in inputs.ground_truth[document_id]
        )
        predicted_by_document[document_id] = _prediction_keys(predictions_by_document[document_id])

    codes = list(RULE_CODES)
    extras = sorted(
        ({key[0] for key in expected_counter} | {key[0] for key in predicted_counter}) - set(codes)
    )
    codes.extend(extras)

    rules: list[RuleMetrics] = []
    for code in codes:
        expected = sum(count for (rule_code, _, _), count in expected_counter.items() if rule_code == code)
        predicted = sum(count for (rule_code, _, _), count in predicted_counter.items() if rule_code == code)
        true_positives = sum(
            min(count, predicted_counter.get(key, 0))
            for key, count in expected_counter.items()
            if key[0] == code
        )
        rules.append(
            RuleMetrics(
                rule_code=code,
                expected=expected,
                predicted=predicted,
                true_positives=true_positives,
                false_positives=predicted - true_positives,
                false_negatives=expected - true_positives,
            )
        )

    mismatches: list[Mismatch] = []
    for document in inputs.documents:
        document_id = document["id"]
        expected = expected_by_document[document_id]
        predicted = predicted_by_document[document_id]
        for (code, start, end), count in (predicted - expected).items():
            mismatches.extend(Mismatch(document_id, code, start, end, "false_positive") for _ in range(count))
        for (code, start, end), count in (expected - predicted).items():
            mismatches.extend(Mismatch(document_id, code, start, end, "false_negative") for _ in range(count))

    return EvaluationReport(
        rules=tuple(rules),
        mismatches=tuple(mismatches),
        document_count=len(inputs.documents),
        expected_count=sum(expected_counter.values()),
        predicted_count=sum(predicted_counter.values()),
    )


def evaluate_corpus(inputs: EvaluationInputs, client: AnalysisClient) -> EvaluationReport:
    predictions_by_document: dict[str, list[dict[str, Any]]] = {}
    for index, document in enumerate(inputs.documents, start=1):
        document_id = document["id"]
        print(f"[{index:02d}/{len(inputs.documents):02d}] analyze {document_id}", flush=True)
        predictions_by_document[document_id] = client.analyze(document["request"])
    return evaluate_predictions(inputs, predictions_by_document)


@dataclass
class ApiClient:
    base_url: str
    token: str
    timeout_seconds: float = 30.0

    def analyze(self, request: dict[str, Any]) -> list[dict[str, Any]]:
        payload = json.dumps(request, ensure_ascii=False).encode("utf-8")
        http_request = urllib.request.Request(
            f"{self.base_url.rstrip('/')}/api/v1/documents",
            data=payload,
            method="POST",
            headers={
                "Authorization": f"Bearer {self.token}",
                "Content-Type": "application/json",
                "Accept": "application/json",
            },
        )
        try:
            with urllib.request.urlopen(http_request, timeout=self.timeout_seconds) as response:
                if response.status != 201:
                    raise EvaluationError(f"API returned HTTP {response.status}, expected 201")
                body = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")[:300]
            raise EvaluationError(f"API returned HTTP {exc.code}: {detail}") from exc
        except (urllib.error.URLError, OSError, json.JSONDecodeError) as exc:
            raise EvaluationError(f"Could not call Citewise API: {exc}") from exc
        findings = body.get("findings")
        if not isinstance(findings, list):
            raise EvaluationError("API response has no findings list")
        return findings


def fetch_token(
    *,
    issuer: str,
    client_id: str,
    username: str,
    password: str,
    timeout_seconds: float = 30.0,
) -> str:
    """Use the local public client's password grant to get an analyst token."""
    token_url = f"{issuer.rstrip('/')}/protocol/openid-connect/token"
    form = urllib.parse.urlencode(
        {
            "grant_type": "password",
            "client_id": client_id,
            "username": username,
            "password": password,
            "scope": "openid profile",
        }
    ).encode("utf-8")
    request = urllib.request.Request(token_url, data=form, method="POST")
    try:
        with urllib.request.urlopen(request, timeout=timeout_seconds) as response:
            token = json.loads(response.read().decode("utf-8")).get("access_token")
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", errors="replace")[:300]
        raise EvaluationError(f"Token endpoint returned HTTP {exc.code}: {detail}") from exc
    except (urllib.error.URLError, OSError, json.JSONDecodeError) as exc:
        raise EvaluationError(f"Could not get a token from {token_url}: {exc}") from exc
    if not isinstance(token, str) or not token:
        raise EvaluationError("Token response did not include an access_token")
    return token


def format_report(report: EvaluationReport) -> str:
    widths = {
        "rule": 28,
        "expected": 8,
        "predicted": 9,
        "tp": 5,
        "fp": 5,
        "fn": 5,
        "precision": 9,
        "recall": 7,
    }
    header = (
        f"{'rule':<{widths['rule']}} {'expected':>{widths['expected']}} {'predicted':>{widths['predicted']}} "
        f"{'TP':>{widths['tp']}} {'FP':>{widths['fp']}} {'FN':>{widths['fn']}} "
        f"{'precision':>{widths['precision']}} {'recall':>{widths['recall']}}"
    )
    lines = [
        "Citewise corpus evaluation",
        f"documents={report.document_count} expectedFindings={report.expected_count} "
        f"predictedFindings={report.predicted_count}",
        f"matching={MATCHING_DESCRIPTION}",
        "",
        header,
        "-" * len(header),
    ]
    for rule in report.rules:
        precision = "n/a" if rule.precision is None else f"{rule.precision:.3f}"
        recall = "n/a" if rule.recall is None else f"{rule.recall:.3f}"
        lines.append(
            f"{rule.rule_code:<{widths['rule']}} {rule.expected:>{widths['expected']}} "
            f"{rule.predicted:>{widths['predicted']}} {rule.true_positives:>{widths['tp']}} "
            f"{rule.false_positives:>{widths['fp']}} {rule.false_negatives:>{widths['fn']}} "
            f"{precision:>{widths['precision']}} {recall:>{widths['recall']}}"
        )
    if report.mismatches:
        lines.append("")
        lines.append(f"mismatches={len(report.mismatches)}")
        for mismatch in report.mismatches[:30]:
            lines.append(
                f"  {mismatch.kind} {mismatch.document_id} "
                f"{mismatch.rule_code} [{mismatch.start},{mismatch.end})"
            )
        if len(report.mismatches) > 30:
            lines.append(f"  ... {len(report.mismatches) - 30} more")
    return "\n".join(lines)


def write_report(report: EvaluationReport, path: Path) -> None:
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(report.to_dict(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def mismatches_by_rule(report: EvaluationReport) -> dict[str, list[Mismatch]]:
    grouped: dict[str, list[Mismatch]] = defaultdict(list)
    for mismatch in report.mismatches:
        grouped[mismatch.rule_code].append(mismatch)
    return dict(grouped)
