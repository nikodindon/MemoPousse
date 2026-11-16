"""Local heartbeat check only, never probes a provider or transcribes audio."""

import sys
import time

from app.config import Settings


def main():
    settings = Settings.from_environment()
    try:
        stamp = float((settings.database_path.parent / "stt-heartbeat").read_text())
        valid = 0 <= time.time() - stamp < settings.stt.timeout + 60
    except (OSError, ValueError):
        valid = False
    return 0 if valid else 1


if __name__ == "__main__":
    sys.exit(main())
