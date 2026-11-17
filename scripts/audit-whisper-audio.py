#!/usr/bin/env python3
"""Signal/decode audit only: no Whisper model, VAD model, or transcription call."""

import argparse
import hashlib
import json
import math
import subprocess
import wave
from pathlib import Path


def statistics(samples, rate):
    import numpy as np

    peak = float(np.max(np.abs(samples))) if samples.size else 0
    rms = (
        float(np.sqrt(np.mean(samples.astype(np.float64) ** 2))) if samples.size else 0
    )
    nonzero = np.flatnonzero(samples != 0)
    frames = [samples[i : i + rate // 50] for i in range(0, len(samples), rate // 50)]
    return {
        "duration_seconds": len(samples) / rate,
        "peak_dbfs": 20 * math.log10(peak) if peak else None,
        "rms_dbfs": 20 * math.log10(rms) if rms else None,
        "clipped_samples": int(np.sum(np.abs(samples) >= 32767 / 32768)),
        "digital_silence_fraction": float(np.mean(samples == 0)),
        "leading_zero_seconds": int(nonzero[0]) / rate
        if nonzero.size
        else len(samples) / rate,
        "trailing_zero_seconds": (len(samples) - 1 - int(nonzero[-1])) / rate
        if nonzero.size
        else 0,
        "low_energy_frame_fraction": sum(
            float(np.sqrt(np.mean(f.astype(np.float64) ** 2))) < 0.01 for f in frames
        )
        / len(frames),
    }


def audit(corpus):
    import numpy as np
    from faster_whisper.audio import decode_audio

    manifest = json.loads((corpus / "manifest.json").read_text())
    results = []
    for case in manifest["cases"]:
        path = corpus / case["file"]
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        if digest != case["sha256"]:
            raise ValueError("Historical source hash changed")
        with wave.open(str(path)) as file:
            rate, channels, width = (
                file.getframerate(),
                file.getnchannels(),
                file.getsampwidth(),
            )
            if (rate, channels, width) != (16000, 1, 2):
                raise ValueError("Expected historical mono PCM16 16kHz")
            pcm = (
                np.frombuffer(file.readframes(file.getnframes()), dtype="<i2").astype(
                    np.float32
                )
                / 32768
            )
        pyav = decode_audio(str(path), sampling_rate=16000)
        ffmpeg = np.frombuffer(
            subprocess.check_output(
                [
                    "ffmpeg",
                    "-v",
                    "error",
                    "-nostdin",
                    "-i",
                    str(path),
                    "-f",
                    "f32le",
                    "-ac",
                    "1",
                    "-ar",
                    "16000",
                    "pipe:1",
                ],
                timeout=30,
            ),
            dtype="<f4",
        )
        equal = len(pcm) == len(pyav) == len(ffmpeg)
        results.append(
            {
                "id": case["id"],
                "sha256": digest,
                "sample_rate": rate,
                "channels": channels,
                "sample_width": width,
                **statistics(pcm, rate),
                "decoded_lengths_match": equal,
                "pyav_max_error": float(np.max(np.abs(pcm - pyav))) if equal else None,
                "ffmpeg_max_error": float(np.max(np.abs(pcm - ffmpeg)))
                if equal
                else None,
                "human_listening_review": "PENDING",
            }
        )
    return results


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--corpus", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.output.exists():
        raise SystemExit("Refuse to overwrite audit evidence")
    args.output.write_text(
        json.dumps(audit(args.corpus), indent=2, ensure_ascii=False) + "\n"
    )
    args.output.chmod(0o600)


if __name__ == "__main__":
    main()
