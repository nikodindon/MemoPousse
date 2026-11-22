#!/usr/bin/env python3
"""Offline vectors from a separate py-fsrs v6.3.3 checkout, never Kotlin output.
Usage: python scripts/fsrs/generate-reference.py /path/to/py-fsrs
Only standard library + py-fsrs typing_extensions; no optimizer/model/LLM.
"""

import json
import subprocess
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path

COMMIT = "e40a5a74799a12c9b15e01559a9b2c9f6be7a648"
root = Path(sys.argv[1]).resolve()
assert (
    subprocess.check_output(
        ["git", "-C", str(root), "rev-parse", "HEAD"], text=True
    ).strip()
    == COMMIT
)
sys.path.insert(0, str(root))
from fsrs import Card, Rating, Scheduler

start = datetime(2026, 1, 1, 12, tzinfo=UTC)
sequences = []
for first in range(1, 5):
    for second in range(1, 5):
        for delay in [0, 60, 600, 86399, 86400, 86401, 86400 * 5, 86400 * 36500]:
            sequences.append(
                (f"pair-{first}-{second}-{delay}", [(0, first), (delay, second)])
            )
for rating in range(1, 5):
    sequences.append(
        (
            f"fifty-{rating}",
            [(0 if i == 0 else 86400 * (i % 13 + 1), rating) for i in range(50)],
        )
    )
sequences.append(
    (
        "mixed-500",
        [
            (0 if i == 0 else [0, 60, 600, 86400, 86400 * 30][i % 5], i % 4 + 1)
            for i in range(500)
        ],
    )
)
sequences.append(
    (
        "example",
        [
            (0, 3),
            (600, 3),
            (3 * 86400, 3),
            (10 * 86400, 4),
            (30 * 86400, 1),
            (600, 3),
            (86400, 3),
        ],
    )
)
scheduler = Scheduler(enable_fuzzing=False)
output = []
for name, events in sequences:
    now = start
    card = Card(card_id=1, due=start)
    rows = []
    for delay, rating in events:
        now += timedelta(seconds=delay)
        card, _ = scheduler.review_card(card, Rating(rating), review_datetime=now)
        rows.append(
            {
                "at": int(now.timestamp() * 1000),
                "rating": rating,
                "stability": card.stability,
                "difficulty": card.difficulty,
                "phase": card.state.name.upper(),
                "step": card.step,
                "due": int(card.due.timestamp() * 1000),
                "recall": scheduler.get_card_retrievability(
                    card, now + timedelta(days=10)
                ),
            }
        )
    output.append({"name": name, "rows": rows})
path = (
    Path(__file__).resolve().parents[2]
    / "android/app/src/test/resources/fsrs/py-fsrs-6.3.3.json"
)
path.write_text(
    json.dumps(
        {"commit": COMMIT, "parameters": list(scheduler.parameters), "cases": output},
        ensure_ascii=False,
        indent=2,
    )
    + "\n"
)
print(
    f"{len(output)} cases, {sum(len(x['rows']) for x in output)} independent transitions"
)
