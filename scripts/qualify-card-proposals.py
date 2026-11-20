#!/usr/bin/env python3
"""Opt-in, fixed ten-case campaign. All live outputs/ledger stay in ignored private storage."""

import hashlib
import json
import os
import sqlite3
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

from app.ai.config import AISettings
from app.ai.provider import OpenAIAdapter, ProviderError
from app.cards.prompt import messages
from app.qualification.cards import (
    HASHES,
    BudgetJournal,
    automatic,
    protocol,
    stale_pipeline,
)

ROOT = Path(__file__).resolve().parents[1]
FOLDER = ROOT / "artifacts/qualification/cards-litellm-20261120-v1"
MODEL = "baidu/ernie-5.5-flash-preview:free"
ALIAS = "openrouter-pool"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def get(url, key=""):
    headers = {"Authorization": "Bearer " + key} if key else {}
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.build_opener(
        urllib.request.ProxyHandler({}), NoRedirect()
    ).open(req, timeout=15) as r:
        if r.status != 200:
            raise ValueError("PREFLIGHT_HTTP")
        return json.load(r)


def preflight():
    # Only the explicitly designated proxy; no other container/project/key discovery.
    raw = subprocess.run(
        ["docker", "inspect", "litellm-proxy"],
        capture_output=True,
        text=True,
        check=True,
    )
    container = json.loads(raw.stdout)[0]
    env = dict(x.split("=", 1) for x in container["Config"]["Env"] if "=" in x)
    key = env.get("LITELLM_MASTER_KEY", "")
    if not key:
        raise ValueError("CONFIGURED_CREDENTIAL_MISSING")
    base = "http://127.0.0.1:4000"
    ready = get(base + "/health/readiness", key)
    if ready.get("status") != "healthy":
        raise ValueError("PROXY_NOT_READY")
    rows = get(base + "/model/info", key)["data"]
    chosen = [x for x in rows if x.get("model_name") == ALIAS]
    if not chosen:
        raise ValueError("ALIAS_MISSING")
    for row in chosen:
        params = row["litellm_params"]
        if (
            params.get("model") != MODEL
            or params.get("custom_llm_provider") != "openrouter"
            or params.get("api_base") not in [None, "https://openrouter.ai/api/v1"]
        ):
            raise ValueError("UNEXPECTED_PROVIDER_OR_MODEL")
    router = get(base + "/router/settings", key)["current_values"]
    if any(
        router.get(k)
        for k in [
            "fallbacks",
            "context_window_fallbacks",
            "content_policy_fallbacks",
            "default_fallbacks",
        ]
    ):
        raise ValueError("FALLBACKS_PRESENT")
    if router.get("default_litellm_params", {}).get("max_retries") != 0:
        raise ValueError("SDK_RETRIES_NOT_DISABLED")
    info = get(
        "https://openrouter.ai/api/v1/models/baidu/ernie-5.5-flash-preview%3Afree/endpoints"
    )["data"]
    endpoints = info.get("endpoints", [])
    if not endpoints:
        raise ValueError("NO_PUBLISHED_UPSTREAM")
    for endpoint in endpoints:
        if (
            endpoint.get("provider_name") != "Baidu"
            or endpoint.get("model_id") != MODEL
        ):
            raise ValueError("UNEXPECTED_PUBLISHED_PROVIDER")
        if any(
            float(endpoint["pricing"].get(k, "-1")) != 0
            for k in ["prompt", "completion"]
        ):
            raise ValueError("NONZERO_OR_UNKNOWN_PRICE")
        if (
            not {"temperature", "max_tokens"}.issubset(
                endpoint.get("supported_parameters", [])
            )
            or endpoint.get("max_completion_tokens", 0) < 4096
        ):
            raise ValueError("UNSUPPORTED_PARAMETERS")
    evidence = {
        "alias": ALIAS,
        "upstream": MODEL,
        "provider": "OpenRouter / Baidu",
        "kind": "cloud",
        "deployment_ids": sorted(x["model_info"]["id"] for x in chosen),
        "container_image_id": container["Image"],
        "router_retries": router["num_retries"],
        "request_retries": 0,
        "sdk_retries": 0,
        "fallbacks": False,
        "timeout": 120,
        "temperature": 0,
        "max_tokens": 4096,
        "upstream_endpoints": [
            {
                "name": x["name"],
                "pricing": x["pricing"],
                "supported_parameters": x["supported_parameters"],
            }
            for x in endpoints
        ],
    }
    settings = AISettings(
        enabled=True,
        kind="cloud",
        url=base + "/v1",
        model=ALIAS,
        api_key=key,
        private_gateway=True,
        timeout=120,
        temperature=0,
        max_tokens=4096,
        max_attempts=1,
        daily_attempt_limit=10,
    )
    return settings, evidence


def write_private(path, data):
    with path.open("x", encoding="utf-8") as f:
        os.chmod(path, 0o600)
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.flush()
        os.fsync(f.fileno())


def run():
    if (
        sys.argv[1:] != ["--run"]
        or os.environ.get("MEMOPOUSSE_TEST_CARDS_LITELLM_CONFIRMED") != "true"
    ):
        raise SystemExit(
            "Explicit --run and campaign authorization environment required"
        )
    manifest = protocol(ROOT / "backend/tests/fixtures/card_qualification_v1.json")
    settings, evidence = preflight()
    FOLDER.mkdir(mode=0o700, parents=True, exist_ok=True)
    os.chmod(FOLDER, 0o700)
    authorization = FOLDER / "authorization.json"
    ledger = FOLDER / "attempts.jsonl"
    identity = {
        "campaign": "cards-litellm-20261120-v1",
        "authorization": "Owner explicit ten-call synthetic campaign",
        "max_calls": 10,
        "frozen_hashes": HASHES,
        "manifest_sha256": hashlib.sha256(
            (ROOT / "backend/tests/fixtures/card_qualification_v1.json").read_bytes()
        ).hexdigest(),
        "prompt_version": "memopousse-cards-1",
        "timeout_deviation": "300s proposed -> 120s cloud client cap",
        "evidence": evidence,
    }
    if authorization.exists():
        if json.loads(authorization.read_text()) != identity or not ledger.exists():
            raise ValueError("AUTHORIZATION_CHANGED_OR_LEDGER_MISSING")
    else:
        if ledger.exists():
            raise ValueError("ORPHANED_LEDGER")
        write_private(authorization, identity)
        ledger.touch(mode=0o600, exist_ok=False)
        descriptor = os.open(FOLDER, os.O_RDONLY)
        os.fsync(descriptor)
        os.close(descriptor)
    cases = manifest["cases"]
    journal = BudgetJournal(ledger, [x["id"] for x in cases])
    try:
        for case in cases[journal.used :]:
            # Revalidate model/free route before reservation and before each possible emission.
            settings, current = preflight()
            if current != evidence:
                raise ValueError("PREFLIGHT_CHANGED_STOP")
            reservation = journal.reserve(case["id"])
            started = time.monotonic()
            completion = None
            result = {
                "case": case["id"],
                "attempt": reservation["attempt"],
                "alias": ALIAS,
                "upstream": MODEL,
                "provider": "OpenRouter / Baidu",
            }
            try:
                adapter = OpenAIAdapter(settings, single_attempt=True)
                if case["id"] == "J_changed_source":
                    observation = stale_pipeline(
                        FOLDER / "J-synthetic.sqlite", settings, case, adapter
                    )
                    completion = observation.pop("completion", None)
                    result["pipeline"] = observation
                else:
                    completion = adapter.complete(
                        "",
                        case["language"],
                        prompt_messages=messages(
                            case["source"], case["source"], case["language"]
                        ),
                    )
                if completion:
                    result["content"] = completion.content
                    result["diagnostics"] = completion.diagnostics
                    result["input_tokens"] = completion.input_tokens
                    result["output_tokens"] = completion.output_tokens
                    try:
                        _, result["automatic"] = automatic(case, completion.content)
                    except (ValueError, UnicodeError):
                        result["validation_error"] = "INVALID_CARD_OUTPUT"
                else:
                    result["error"] = result.get("pipeline", {}).get(
                        "error", "NO_COMPLETION"
                    )
                    result["diagnostics"] = result.get("pipeline", {}).get(
                        "diagnostics", {}
                    )
            except ProviderError as error:
                result["error"] = error.code
                result["diagnostics"] = error.diagnostics
            except (
                OSError,
                ValueError,
                RuntimeError,
                TypeError,
                KeyError,
                sqlite3.Error,
            ) as error:
                result["error"] = "RUNNER_" + type(error).__name__
            result["duration_seconds"] = time.monotonic() - started
            write_private(FOLDER / (case["id"] + ".json"), result)
            journal.append(
                {
                    "event": "RESULT",
                    "case": case["id"],
                    "attempt": reservation["attempt"],
                    "error": result.get("error", result.get("validation_error")),
                    "duration_seconds": result["duration_seconds"],
                }
            )
            diag = result.get("diagnostics", {})
            if diag.get("x-litellm-model-id") not in [
                None,
                *evidence["deployment_ids"],
            ]:
                raise ValueError("UNEXPECTED_DEPLOYMENT_STOP")
            observed = diag.get("model", "")
            if observed and not (
                observed == ALIAS
                or observed.startswith("baidu/ernie-5.5-flash-preview")
            ):
                raise ValueError("UNEXPECTED_MODEL_STOP")
            announced = result.get("diagnostics", {}).get("model")
            if (
                completion
                and announced
                and announced not in [ALIAS, MODEL]
                and not announced.startswith("baidu/ernie-5.5-flash-preview-20261110")
            ):
                raise ValueError("UNEXPECTED_ANNOUNCED_MODEL_STOP")
            for key in [
                "x-litellm-attempted-retries",
                "x-litellm-attempted-fallbacks",
                "x-litellm-response-cost",
            ]:
                if key in diag and float(diag[key]) != 0:
                    raise ValueError("RETRY_FALLBACK_OR_COST_STOP")
            if result.get("error") in [
                "PROVIDER_AUTH",
                "REDIRECT",
                "CONFIGURATION",
                "DESTINATION",
                "MODEL_OR_REQUEST",
            ]:
                raise ValueError("PROVIDER_ACCESS_STOP")
            print(
                f"{case['id']}: attempt {reservation['attempt']}/10 recorded",
                flush=True,
            )
            delay = 3.2 - (time.monotonic() - started)
            if delay > 0:
                time.sleep(delay)
        print(
            f"Campaign attempts: {journal.used}/10; no further generation permitted",
            flush=True,
        )
    finally:
        journal.close()


if __name__ == "__main__":
    run()
