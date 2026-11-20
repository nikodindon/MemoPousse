"""Separate supervised process: python -m app.ai_worker [--once]."""

import argparse
import json
import signal
import threading

from app.ai.storage import AIStore
from app.ai.worker import Worker
from app.cards.storage import CardStore
from app.cards.worker import CardWorker
from app.config import Settings
from app.storage import Store


def main():
    parser = argparse.ArgumentParser(description="MemoPousse optional durable AI worker")
    parser.add_argument("--once", action="store_true", help="Process at most one due job")
    args = parser.parse_args()
    settings = Settings.from_environment()
    queue = AIStore(Store(settings.database_path), settings.ai)
    worker = Worker(queue)
    cards = CardWorker(CardStore(queue.store, settings.ai, settings.cards_enabled))
    turn = False
    stopped = threading.Event()
    for sig in (signal.SIGINT, signal.SIGTERM):
        signal.signal(sig, lambda *_: stopped.set())
    while not stopped.is_set():
        processed = (
            (cards.run_once() or worker.run_once())
            if turn
            else (worker.run_once() or cards.run_once())
        )
        turn = not turn
        if args.once:
            print(json.dumps(queue.metrics()))  # Aggregated counts only, no IDs or content.
            break
        if not processed:
            stopped.wait(5)


if __name__ == "__main__":
    main()
