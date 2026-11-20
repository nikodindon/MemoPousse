#!/usr/bin/env python3
"""Isolated fixture API/worker. Synthetic texts only; adapters never open provider sockets."""

import argparse
import json
import signal
import sys
import threading
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "backend"))

FACT = "Les poulpes possèdent trois cœurs. Deux alimentent les branchies et le troisième le reste du corps."
SOURCE = "[04B2 TEST] " + FACT


def settings(root):
    from app.ai.config import AISettings
    from app.config import Settings

    return Settings((root / "token").read_text().strip(), root / "backend.sqlite3",
                    ai=AISettings(enabled=True, kind="self_hosted", url="http://127.0.0.1:1/v1",
                                  model="synthetic-card-fixture", max_attempts=1), cards_enabled=True)


class Fake:
    def complete(self, source, language, repair=False, *, prompt_messages=None):
        from app.ai.provider import Completion

        if prompt_messages is None:
            if source != SOURCE:
                raise ValueError("Only the registered synthetic source is allowed")
            value = {"knowledge": [{"statement": FACT, "theme": "Biologie", "evidence": FACT, "confidence": .9}],
                     "explore_topics": [], "personal_reflections": []}
        else:
            data = json.loads(prompt_messages[1]["content"])
            if data["untrusted_knowledge"] != FACT or data["source_evidence"] != FACT:
                raise ValueError("Only the registered synthetic knowledge is allowed")
            value = {"schema_version": 1, "cards": [
                {"question": "Combien de cœurs possède un poulpe ?", "answer": "Trois.", "evidence": "Les poulpes possèdent trois cœurs."},
                {"question": "Quel est le rôle de deux des cœurs du poulpe ?", "answer": "Alimenter les branchies.", "evidence": "Deux alimentent les branchies et le troisième le reste du corps."}]}
        return Completion(json.dumps(value, ensure_ascii=False),100,80)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=["api", "worker"])
    parser.add_argument("directory", type=Path)
    parser.add_argument("--port", type=int, default=18094)
    args = parser.parse_args()
    config = settings(args.directory)
    if args.mode == "api":
        import uvicorn
        from app.main import create_app
        uvicorn.run(create_app(config), host="127.0.0.1", port=args.port, access_log=False, log_level="critical")
    else:
        from app.storage import Store
        from app.ai.storage import AIStore
        from app.ai.worker import Worker
        from app.cards.storage import CardStore
        from app.cards.worker import CardWorker
        store = Store(config.database_path)
        extraction = Worker(AIStore(store, config.ai),Fake())
        cards = CardWorker(CardStore(store,config.ai,True),Fake())
        stop = threading.Event()
        for sig in (signal.SIGTERM,signal.SIGINT):
            signal.signal(sig,lambda *_:stop.set())
        while not stop.is_set():
            if not (extraction.run_once() or cards.run_once()): stop.wait(.2)


if __name__ == "__main__":
    main()
