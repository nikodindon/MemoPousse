"""One homogeneous 02C campaign, dormant until its separate explicit budget approval."""

import os
import time

import pytest
from pydantic import ValidationError
from qwen_final_campaign import ENDPOINT, MODEL, SCENARIOS, Journal, automatic_errors, check_prompt

from app.ai.config import AISettings
from app.ai.models import parse_extraction, strict_json
from app.ai.provider import OpenAIAdapter, ProviderError


def approved_settings():
    if os.environ.get("MEMOPOUSSE_TEST_QWEN_02C_CONFIRMED") != "true":
        pytest.skip("02C budget of 12 generations requires separate explicit confirmation")
    check_prompt()
    path = os.environ.get("MEMOPOUSSE_TEST_QWEN_02C_JOURNAL", "")
    if not path:
        pytest.fail("A new dedicated 02C journal is required", pytrace=False)
    return Journal(path), AISettings(
        enabled=True,
        kind="self_hosted",
        url=ENDPOINT,
        model=MODEL,
        tailscale_http_address="100.91.114.49",
        timeout=1200,
        temperature=0,
        max_tokens=1024,
        max_attempts=1,
    )


@pytest.mark.parametrize("case", SCENARIOS, ids=[case["id"] for case in SCENARIOS])
def test_qwen_final_campaign(case):
    journal, settings = approved_settings()
    journal.reserve(case["id"])  # Durable before network; errors and interruption consume budget.
    started = time.monotonic()
    result = None
    extraction = None
    errors = []
    stage = "transport"
    try:
        result = OpenAIAdapter(settings).complete(case["source"], "fr", repair=False)
        stage = "json"
        strict_json(result.content)
        stage = "schema_or_evidence"
        extraction = parse_extraction(result.content, case["source"])
        stage = "classification_screening"
        errors = automatic_errors(extraction, case)
    except ProviderError as error:
        errors = [error.code]
        if error.code in {"TRUNCATED", "EMPTY", "INVALID_OUTPUT", "REFUSAL"}:
            stage = "generation_or_format"
        elif error.code in {"PROVIDER_AUTH", "MODEL_OR_REQUEST", "RATE_LIMIT"}:
            stage = "api"
    except ValidationError:
        errors = ["SCHEMA"]
        stage = "schema"
    except ValueError:
        errors = ["JSON"] if stage == "json" else ["EVIDENCE"]
    # Full content is synthetic, private local journal only; never production logs or stdout.
    journal.finish(
        case["id"],
        latency=time.monotonic() - started,
        automatic_status="FAIL" if errors else "PASS",
        errors=errors,
        stage=stage,
        input_tokens=result.input_tokens if result else None,
        output_tokens=result.output_tokens if result else None,
        response_content=result.content if result else None,
        extraction=extraction.model_dump() if extraction else None,
        manual_review="PENDING",
    )
    if errors:
        pytest.fail("02C " + case["id"] + ": " + ",".join(errors), pytrace=False)
