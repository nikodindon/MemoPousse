#!/usr/bin/env python3
"""Synthetic OpenAI-compatible fixture, NEVER imported by production app code.

Only recognizes these fixed test sentences, not an extraction implementation.
No prompts, credentials or raw outputs are logged. No model/cloud is contacted.
"""

import argparse
import json
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

FACT = "Le Japon compte 47 préfectures."
TOPIC = "J’aimerais comprendre la restauration de Meiji."
REFLECTION = "Je préfère étudier le matin."


def result(source):
    fact = next(
        (quote for quote in (FACT, "Le Japon compte 47 prefectures.") if quote in source), None
    )
    return {
        "knowledge": (
            [{"statement": FACT, "theme": "Japon", "evidence": fact, "confidence": 0.8}]
            if fact is not None
            else []
        ),
        "explore_topics": (
            [
                {
                    "topic": "La restauration de Meiji",
                    "context": "Curiosité historique",
                    "evidence": TOPIC,
                    "confidence": 0.8,
                }
            ]
            if TOPIC in source
            else []
        ),
        "personal_reflections": (
            [{"reflection": REFLECTION, "evidence": REFLECTION, "confidence": 0.8}]
            if REFLECTION in source
            else []
        ),
    }


def main():
    parser = argparse.ArgumentParser(description="Synthetic LLM protocol test fixture only")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--count-file", type=Path)
    args = parser.parse_args()
    calls = int(args.count_file.read_text()) if args.count_file and args.count_file.exists() else 0

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            nonlocal calls
            length = int(self.headers.get("Content-Length", "0"))
            if self.path != "/v1/chat/completions" or not 0 < length <= 200_000:
                self.send_error(400)
                return
            try:
                payload = json.loads(self.rfile.read(length))
                data = json.loads(payload["messages"][1]["content"])
                if "untrusted_knowledge" in data:
                    output = (
                        {
                            "schema_version": 1,
                            "cards": [
                                {
                                    "question": "Combien de préfectures compte le Japon ?",
                                    "answer": "47.",
                                    "evidence": FACT,
                                }
                            ],
                        }
                        if FACT in data["source_evidence"]
                        else {"schema_version": 1, "cards": []}
                    )
                else:
                    output = result(data["untrusted_capture"])
                body = json.dumps(
                    {
                        "choices": [
                            {
                                "finish_reason": "stop",
                                "message": {
                                    "role": "assistant",
                                    "content": json.dumps(output, ensure_ascii=False),
                                },
                            }
                        ],
                        "usage": {"prompt_tokens": 100, "completion_tokens": 80},
                    }
                ).encode()
            except (ValueError, KeyError, IndexError, TypeError):
                self.send_error(400)
                return
            calls += 1
            if args.count_file:
                args.count_file.write_text(str(calls))
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    with HTTPServer((args.host, args.port), Handler) as server:
        server.serve_forever()


if __name__ == "__main__":
    main()
