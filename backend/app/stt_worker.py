"""Separate optional STT process. Never loads a model in the capture API."""

import argparse
import signal
import threading
import time

from app.config import Settings
from app.storage import Store
from app.stt.storage import AudioStore
from app.stt.worker import STTWorker


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--once", action="store_true")
    args = parser.parse_args()
    settings = Settings.from_environment()
    queue = AudioStore(Store(settings.database_path), settings.stt)
    stopped = threading.Event()
    for sig in (signal.SIGTERM, signal.SIGINT):
        signal.signal(sig, lambda *_: stopped.set())
    queue.cleanup_orphans()
    heartbeat = queue.store.path.parent / "stt-heartbeat"
    worker = STTWorker(queue)
    while not stopped.is_set():
        heartbeat.write_text(str(time.time()))
        worked = worker.run_once()
        heartbeat.write_text(str(time.time()))
        if args.once:
            break
        if not worked:
            stopped.wait(5)


if __name__ == "__main__":
    main()
