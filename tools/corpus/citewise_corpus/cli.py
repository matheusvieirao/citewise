"""Command line interface for the Citewise corpus generator/evaluator."""

from __future__ import annotations

import argparse
import os
import sys
from collections.abc import Sequence
from pathlib import Path

from citewise_corpus.evaluate import (
    ApiClient,
    EvaluationError,
    evaluate_corpus,
    fetch_token,
    format_report,
    load_inputs,
    write_report,
)
from citewise_corpus.generator import write_generated

DEFAULT_GENERATED_DIR = Path(__file__).resolve().parent.parent / "generated"


def _parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m citewise_corpus",
        description="Synthetic Citewise corpus generator and per-rule API evaluator.",
    )
    subparsers = parser.add_subparsers(dest="command", required=True)

    generate = subparsers.add_parser("generate", help="write documents.json and ground_truth.json")
    generate.add_argument("--output", type=Path, default=DEFAULT_GENERATED_DIR)
    generate.add_argument(
        "--check",
        action="store_true",
        help="exit 1 instead of writing when the generated files are stale",
    )

    evaluate = subparsers.add_parser("evaluate", help="call the API and score per-rule precision/recall")
    evaluate.add_argument("--base-url", default="http://localhost:8080")
    evaluate.add_argument("--issuer", default="http://localhost:8081/realms/citewise")
    evaluate.add_argument("--client-id", default="citewise-cli")
    evaluate.add_argument("--username", default="analyst")
    evaluate.add_argument(
        "--password",
        default=os.environ.get("CITEWISE_CORPUS_PASSWORD"),
        help="local Keycloak password (or CITEWISE_CORPUS_PASSWORD); not needed with --token",
    )
    evaluate.add_argument(
        "--token",
        default=os.environ.get("CITEWISE_CORPUS_TOKEN"),
        help="existing bearer token to use instead of a password grant",
    )
    evaluate.add_argument("--documents", type=Path, default=DEFAULT_GENERATED_DIR / "documents.json")
    evaluate.add_argument("--ground-truth", type=Path, default=DEFAULT_GENERATED_DIR / "ground_truth.json")
    evaluate.add_argument("--json-report", type=Path, help="also write the full report as JSON")
    evaluate.add_argument("--timeout-seconds", type=float, default=30.0)
    return parser


def main(argv: Sequence[str] | None = None) -> int:
    args = _parser().parse_args(argv)
    if args.command == "generate":
        if args.check:
            if write_generated(args.output, check=True):
                print("Corpus files are current.")
                return 0
            print(
                "Corpus files are stale. Run: python -m citewise_corpus generate",
                file=sys.stderr,
            )
            return 1
        write_generated(args.output)
        print(f"Wrote {args.output / 'documents.json'} and {args.output / 'ground_truth.json'}")
        return 0

    if args.command == "evaluate":
        try:
            token = args.token
            if not token:
                if not args.password:
                    print(
                        "error: pass --password, set CITEWISE_CORPUS_PASSWORD, "
                        "or pass --token/ CITEWISE_CORPUS_TOKEN",
                        file=sys.stderr,
                    )
                    return 2
                token = fetch_token(
                    issuer=args.issuer,
                    client_id=args.client_id,
                    username=args.username,
                    password=args.password,
                    timeout_seconds=args.timeout_seconds,
                )
            inputs = load_inputs(args.documents, args.ground_truth)
            client = ApiClient(args.base_url, token, args.timeout_seconds)
            report = evaluate_corpus(inputs, client)
        except EvaluationError as exc:
            print(f"error: {exc}", file=sys.stderr)
            return 2
        print(format_report(report))
        if args.json_report:
            write_report(report, args.json_report)
            print(f"Wrote {args.json_report}")
        return 0

    return 2
