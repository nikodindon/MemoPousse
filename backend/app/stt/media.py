"""Bounded inspection of local files only; no external media protocols or payload logs."""

import array
import json
import subprocess
from pathlib import Path

MAX_BYTES = 8 * 1024 * 1024
MAX_SECONDS = 120
MIMES = {"audio/mp4", "audio/wav", "audio/x-wav"}


class STTError(Exception):
    def __init__(self, code):
        self.code = code
        super().__init__(code)


def inspect_audio(path: Path, mime: str, decode=False):
    if mime not in MIMES:
        raise STTError("FORMAT")
    if not 12 <= path.stat().st_size <= MAX_BYTES:
        raise STTError("SIZE")
    with path.open("rb") as f:
        header = f.read(12)
    wav = header[:4] == b"RIFF" and header[8:12] == b"WAVE"
    mp4 = header[4:8] == b"ftyp"
    if (mime in {"audio/wav", "audio/x-wav"} and not wav) or (mime == "audio/mp4" and not mp4):
        raise STTError("FORMAT")
    input_options = (
        ["-f", "wav"] if wav else ["-f", "mov", "-enable_drefs", "0", "-use_absolute_path", "0"]
    )
    try:
        result = subprocess.run(
            [
                "ffprobe",
                "-v",
                "error",
                "-protocol_whitelist",
                "file,pipe",
                *input_options,
                "-i",
                str(path),
                "-show_entries",
                "stream=codec_type,codec_name,channels,sample_rate:format=duration,format_name",
                "-of",
                "json",
            ],
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
            timeout=10,
            check=False,
        )
        if result.returncode or len(result.stdout) > 16384:
            raise STTError("DECODE")
        info = json.loads(result.stdout)
        streams = info["streams"]
        duration = float(info["format"]["duration"])
        if len(streams) != 1 or streams[0]["codec_type"] != "audio":
            raise STTError("FORMAT")
        if (wav and not streams[0]["codec_name"].startswith("pcm_")) or (
            mp4 and streams[0]["codec_name"] != "aac"
        ):
            raise STTError("FORMAT")
        if not 0.05 <= duration <= MAX_SECONDS:
            raise STTError("DURATION")
        if (
            not 1 <= int(streams[0]["channels"]) <= 2
            or not 8000 <= int(streams[0]["sample_rate"]) <= 48000
        ):
            raise STTError("FORMAT")
        if decode:
            decoded = subprocess.run(
                [
                    "ffmpeg",
                    "-v",
                    "error",
                    "-nostdin",
                    "-threads",
                    "1",
                    "-protocol_whitelist",
                    "file,pipe",
                    *input_options,
                    "-i",
                    str(path),
                    "-vn",
                    "-t",
                    "121",
                    "-ac",
                    "1",
                    "-ar",
                    "16000",
                    "-f",
                    "s16le",
                    "-",
                ],
                stdout=subprocess.PIPE,
                stderr=subprocess.DEVNULL,
                timeout=15,
                check=False,
            )
            if decoded.returncode or not decoded.stdout:
                raise STTError("DECODE")
            pcm = array.array("h")
            pcm.frombytes(decoded.stdout)
            if len(pcm) > MAX_SECONDS * 16000:
                raise STTError("DURATION")
            if max(abs(n) for n in pcm) < 128:
                return duration, True
        return duration, False
    except STTError:
        raise
    except FileNotFoundError:
        raise STTError("DECODER_UNAVAILABLE") from None
    except subprocess.TimeoutExpired:
        raise STTError("DECODE_TIMEOUT") from None
    except (ValueError, KeyError, TypeError, OSError):
        raise STTError("DECODE") from None
