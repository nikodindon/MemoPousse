#!/usr/bin/env python3
"""Generate audible local TTS speech; never downloads, calls a cloud or rewrites references."""

import argparse
import hashlib
import json
import os
import random
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tts-root", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    if (args.output / "manifest.json").exists():
        raise SystemExit("Refuse to replace an existing corpus")
    references = json.loads(
        (ROOT / "backend/tests/fixtures/whisper_03b.json").read_text()
    )
    env = {
        **os.environ,
        "LD_LIBRARY_PATH": str(args.tts_root / "usr/lib/x86_64-linux-gnu"),
    }

    def execute(command, text=None):
        subprocess.run(
            [str(c) for c in command],
            input=text.encode() if text else None,
            env=env,
            check=True,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=60,
        )

    def speech(text, language, output):
        if language == "fr":
            execute(
                [
                    args.tts_root / "usr/bin/espeak-ng",
                    "-v",
                    "fr-fr",
                    "-s",
                    "155",
                    "-w",
                    output,
                    text,
                ]
            )
        else:
            execute(
                [
                    args.tts_root / "usr/bin/open_jtalk",
                    "-x",
                    args.tts_root / "var/lib/mecab/dic/open-jtalk/naist-jdic",
                    "-m",
                    args.tts_root
                    / "usr/share/hts-voice/nitech-jp-atr503-m001/nitech_jp_atr503_m001.htsvoice",
                    "-ow",
                    output,
                ],
                text,
            )

    manifest = []
    with tempfile.TemporaryDirectory(dir=args.output) as work:
        work = Path(work)
        for case in references["cases"]:
            target = args.output / (case["id"] + ".wav")
            if case["id"] == "A8":
                rng = random.Random(3026)
                with wave.open(str(target), "wb") as f:
                    f.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
                    samples = []
                    previous = 0.0
                    for i in range(8 * 16000):
                        # Quiet deterministic filtered noise between digital pauses, no speech.
                        previous = 0.92 * previous + rng.gauss(0, 240)
                        value = (
                            int(max(-2500, min(2500, previous)))
                            if 2 * 16000 <= i < 6 * 16000
                            else 0
                        )
                        samples.append(value)
                    f.writeframes(struct.pack("<" + "h" * len(samples), *samples))
                origin = "seeded digital silence / filtered noise, seed=3026"
            else:
                raw = work / "raw.wav"
                if case["id"] == "A7":
                    speech(
                        "J'apprends une expression japonaise :", "fr", work / "fr.wav"
                    )
                    speech("今日は新しいことを学びました。", "ja", work / "ja.wav")
                    execute(
                        [
                            "ffmpeg",
                            "-y",
                            "-v",
                            "error",
                            "-i",
                            work / "fr.wav",
                            "-i",
                            work / "ja.wav",
                            "-filter_complex",
                            "[0:a][1:a]concat=n=2:v=0:a=1",
                            "-ac",
                            "1",
                            "-ar",
                            "16000",
                            raw,
                        ]
                    )
                else:
                    speech(case["reference"], case["expected_language"], raw)
                execute(
                    [
                        "ffmpeg",
                        "-y",
                        "-v",
                        "error",
                        "-i",
                        raw,
                        "-af",
                        "adelay=500,apad=pad_dur=0.5",
                        "-ac",
                        "1",
                        "-ar",
                        "16000",
                        "-c:a",
                        "pcm_s16le",
                        target,
                    ]
                )
                origin = (
                    "eSpeak NG 1.51 fr-fr / Open JTalk 1.11 Nitech HTS 1.05; local TTS"
                )
            with wave.open(str(target)) as f:
                duration = f.getnframes() / f.getframerate()
            manifest.append(
                {
                    **case,
                    "file": target.name,
                    "sha256": hashlib.sha256(target.read_bytes()).hexdigest(),
                    "duration_seconds": duration,
                    "format": "WAV PCM16 mono 16000 Hz",
                    "origin": origin,
                }
            )
    result = {
        "version": references["version"],
        "reference_sha256": hashlib.sha256(
            (ROOT / "backend/tests/fixtures/whisper_03b.json").read_bytes()
        ).hexdigest(),
        "cases": manifest,
    }
    (args.output / "manifest.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2)
    )
    print(
        "Prepared",
        len(manifest),
        "fixed-reference speech/noise clips; no transcription performed.",
    )


if __name__ == "__main__":
    main()
