from collections import Counter
from pathlib import Path

from citewise_corpus.cli import main
from citewise_corpus.generator import RULE_CODES, build_corpus, render_corpus, write_generated

GENERATED_DIR = Path(__file__).resolve().parents[1] / "generated"


def test_committed_corpus_matches_current_generator() -> None:
    documents_text, truth_text = render_corpus()
    assert (GENERATED_DIR / "documents.json").read_text(encoding="utf-8") == documents_text
    assert (GENERATED_DIR / "ground_truth.json").read_text(encoding="utf-8") == truth_text


def test_generated_corpus_has_known_composition_and_valid_spans() -> None:
    documents, truth = build_corpus()

    assert len(documents) == 46
    assert len(truth) == 46
    assert [document["id"] for document in documents] == [entry["id"] for entry in truth]
    assert len({document["id"] for document in documents}) == 46

    counts = Counter(finding["ruleCode"] for entry in truth for finding in entry["expectedFindings"])
    assert counts == {
        "AMOUNT_WORDS_MISMATCH": 8,
        "INVALID_TAX_ID": 6,
        "MISSING_REQUIRED_FIELD": 8,
        "INVALID_DATE": 9,
        "CITATION_NOT_FOUND": 7,
        "CITATION_REPEALED": 6,
        "CITATION_INCOMPLETE": 6,
        "HEADER_INCONSISTENCY": 10,
    }
    assert set(counts) == set(RULE_CODES)
    assert sum(counts.values()) == 60
    assert sum(1 for entry in truth if not entry["expectedFindings"]) == 6

    documents_by_id = {document["id"]: document for document in documents}
    for entry in truth:
        document_id = entry["id"]
        text = documents_by_id[document_id]["request"]["text"]
        for finding in entry["expectedFindings"]:
            assert 0 <= finding["start"] <= finding["end"] <= len(text)
            if finding["ruleCode"] == "MISSING_REQUIRED_FIELD":
                assert finding["start"] == finding["end"] == text.index("BODY")


def test_controls_have_no_expected_findings_and_injections_are_explicit() -> None:
    documents, truth = build_corpus()
    truth_by_id = {entry["id"]: entry for entry in truth}

    for document_id in [
        "clean-lease",
        "clean-expense",
        "clean-resident",
        "near-valid-cpf-lease",
        "near-valid-cnpj-expense",
        "near-valid-date-resident",
    ]:
        assert truth_by_id[document_id]["expectedFindings"] == []

    assert len([doc for doc in documents if doc["id"].startswith("multi-")]) == 8
    assert len([entry for entry in truth if len(entry["expectedFindings"]) > 1]) == 9
    assert any(
        finding["ruleCode"] == "HEADER_INCONSISTENCY"
        for finding in truth_by_id["multi-expense-02"]["expectedFindings"]
    )


def test_write_generated_is_deterministic_and_check_detects_staleness(tmp_path: Path) -> None:
    assert main(["generate", "--output", str(tmp_path)]) == 0
    assert write_generated(tmp_path, check=True)
    assert (tmp_path / "documents.json").exists()
    assert (tmp_path / "ground_truth.json").exists()

    (tmp_path / "documents.json").write_text("{}", encoding="utf-8")
    assert not write_generated(tmp_path, check=True)
    assert main(["generate", "--output", str(tmp_path), "--check"]) == 1


def test_write_generated_can_create_missing_output_directory(tmp_path: Path) -> None:
    target = tmp_path / "nested" / "corpus"
    assert write_generated(target)
    assert (target / "ground_truth.json").is_file()
