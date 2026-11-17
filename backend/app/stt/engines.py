"""No SDK or model is loaded in FastAPI. All engine calls run in a supervised worker child."""

import ctypes
import hashlib
import http.client
import multiprocessing
import os
import signal
import socket
import ssl
import sys
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Protocol
from urllib.parse import urlsplit

from app.ai.models import strict_json
from app.ai.provider import permitted
from app.stt.media import STTError, inspect_audio


@dataclass
class Transcript:
    text: str
    language: str = ""
    reported_model: str = ""
    metrics: dict = field(default_factory=dict)


class TranscriptionEngine(Protocol):
    def transcribe(self, path: Path, language: str, mime: str) -> Transcript: ...


class LiteLLMTranscriptionEngine:
    def __init__(self, settings):
        self.settings = settings

    def transcribe(self, path, language, mime):
        settings = self.settings.network()
        url = urlsplit(settings.endpoint())
        deadline = time.monotonic() + settings.timeout
        try:
            addresses = socket.getaddrinfo(
                url.hostname,
                url.port or (443 if url.scheme == "https" else 80),
                type=socket.SOCK_STREAM,
            )
        except OSError:
            raise STTError("UNAVAILABLE") from None
        if not addresses or any(
            not permitted(a[4][0], settings.kind, url.scheme, settings.private_gateway)
            for a in addresses
        ):
            raise STTError("DESTINATION")

        class Pinned(http.client.HTTPConnection):
            def connect(inner):
                family, typ, protocol, _, addr = addresses[0]
                inner.sock = socket.socket(family, typ, protocol)
                inner.sock.settimeout(max(0.01, deadline - time.monotonic()))
                inner.sock.connect(addr)
                if url.scheme == "https":
                    inner.sock = ssl.create_default_context().wrap_socket(
                        inner.sock, server_hostname=url.hostname
                    )

        conn = Pinned(
            url.hostname,
            url.port or (443 if url.scheme == "https" else 80),
            timeout=settings.timeout,
        )
        boundary = "memopousse-" + os.urandom(16).hex()

        def field(name, value):
            return (
                f'--{boundary}\r\nContent-Disposition: form-data; name="{name}"\r\n\r\n{value}\r\n'
            ).encode()

        prefix = field("model", settings.model) + field("response_format", "json")
        if language:
            prefix += field("language", language)
        filename = "audio.m4a" if mime == "audio/mp4" else "audio.wav"
        prefix += (
            f'--{boundary}\r\nContent-Disposition: form-data; name="file"; '
            f'filename="{filename}"\r\nContent-Type: {mime}\r\n\r\n'
        ).encode()
        suffix = f"\r\n--{boundary}--\r\n".encode()
        try:
            conn.putrequest("POST", url.path + "/audio/transcriptions")
            if settings.api_key:
                conn.putheader("Authorization", "Bearer " + settings.api_key)
            conn.putheader("Content-Type", "multipart/form-data; boundary=" + boundary)
            conn.putheader("Content-Length", str(len(prefix) + path.stat().st_size + len(suffix)))
            conn.endheaders()
            conn.send(prefix)
            with path.open("rb") as file:
                while chunk := file.read(65536):
                    conn.send(chunk)
            conn.send(suffix)
            response = conn.getresponse()
            status = response.status
            if status in {401, 403}:
                raise STTError("AUTH")
            if status == 404:
                raise STTError("MODEL_OR_ROUTE")
            if status == 413:
                raise STTError("SIZE")
            if status == 429:
                raise STTError("RATE_LIMIT")
            if status >= 500:
                raise STTError("UNAVAILABLE")
            if 300 <= status < 400:
                raise STTError("REDIRECT")
            if status != 200:
                raise STTError("MODEL_OR_REQUEST")
            body = response.read(262145)
            if len(body) > 262144:
                raise STTError("INVALID_RESPONSE")
            data = strict_json(body)
            text = data.get("text")
            if not isinstance(text, str) or len(text) > 20000 or "\x00" in text:
                raise STTError("INVALID_RESPONSE")
            return Transcript(text)
        except STTError:
            raise
        except ssl.SSLError:
            raise STTError("TLS") from None
        except TimeoutError:
            raise STTError("TIMEOUT") from None
        except (OSError, http.client.HTTPException):
            raise STTError("UNAVAILABLE") from None
        except (ValueError, TypeError, AttributeError):
            raise STTError("INVALID_RESPONSE") from None
        finally:
            conn.close()


class FasterWhisperEngine:
    def __init__(self, settings):
        self.settings = settings
        self._model = None
        self.last_metrics = {}

    def transcribe(self, path, language, mime):
        started = time.monotonic()
        model_path = Path(self.settings.model_path)
        # faster-whisper otherwise falls back to an online tokenizer even when
        # WhisperModel(local_files_only=True) was requested for the weights.
        if not model_path.is_dir() or any(
            not (model_path / name).is_file()
            for name in ("model.bin", "config.json", "tokenizer.json")
        ):
            raise STTError("MODEL_UNAVAILABLE")
        try:
            from faster_whisper import WhisperModel
            from faster_whisper.audio import decode_audio
        except ImportError:
            raise STTError("ENGINE_UNAVAILABLE") from None
        try:
            load_started = time.monotonic()
            if self._model is None:
                self._model = WhisperModel(
                    str(model_path),
                    device=self.settings.device,
                    compute_type=self.settings.compute_type,
                    local_files_only=True,
                    cpu_threads=self.settings.cpu_threads,
                    num_workers=1,
                )
            loaded = time.monotonic()
            audio = decode_audio(str(path), sampling_rate=16000)
            decoded = time.monotonic()
            segments, info = self._model.transcribe(
                audio,
                language=language or None,
                task="transcribe",
                vad_filter=self.settings.vad,
                condition_on_previous_text=False,
                beam_size=self.settings.beam_size,
            )
            collected = list(segments)
            text = " ".join(s.text.strip() for s in collected).strip()
            if len(text) > 20000:
                raise STTError("INVALID_RESPONSE")
            finished = time.monotonic()
            self.last_metrics = {
                "segment_count": len(collected),
                "segments": [
                    {
                        name: getattr(s, name, None)
                        for name in (
                            "start",
                            "end",
                            "temperature",
                            "avg_logprob",
                            "no_speech_prob",
                            "compression_ratio",
                        )
                    }
                    for s in collected
                ],
                "audio_seconds": len(audio) / 16000,
                "vad_audio_seconds": getattr(info, "duration_after_vad", None),
                "load_seconds": loaded - load_started,
                "decode_seconds": decoded - loaded,
                "inference_seconds": finished - decoded,
                "total_seconds": finished - started,
            }
            return Transcript(text, info.language, metrics=self.last_metrics)
        except STTError:
            raise
        except Exception:
            raise STTError("ENGINE_FAILURE") from None


def _child(pipe, settings, path, language, mime, expected_hash, parent):
    if sys.platform == "linux":
        ctypes.CDLL(None).prctl(1, signal.SIGKILL)
        if os.getppid() != parent:
            return
    try:
        digest = hashlib.sha256()
        with Path(path).open("rb") as f:
            while data := f.read(65536):
                digest.update(data)
        if digest.hexdigest() != expected_hash:
            raise STTError("HASH")
        _, silent = inspect_audio(Path(path), mime, decode=True)
        if silent:
            result = Transcript("")
        else:
            engine = (
                LiteLLMTranscriptionEngine(settings)
                if settings.engine == "litellm"
                else FasterWhisperEngine(settings)
            )
            result = engine.transcribe(Path(path), language, mime)
        pipe.send(("OK", result))
    except STTError as e:
        pipe.send((e.code, None))
    except Exception:
        pipe.send(("INTERNAL", None))
    finally:
        pipe.close()


class SupervisedEngine:
    def __init__(self, settings):
        self.settings = settings

    def transcribe(self, path, language, mime, expected_hash):
        context = multiprocessing.get_context("spawn")
        reader, writer = context.Pipe(duplex=False)
        child = context.Process(
            target=_child,
            args=(writer, self.settings, str(path), language, mime, expected_hash, os.getpid()),
        )
        child.start()
        writer.close()
        try:
            if not reader.poll(self.settings.timeout + 2):
                raise STTError("TIMEOUT")
            code, result = reader.recv()
            if code != "OK":
                raise STTError(code)
            return result
        except EOFError:
            raise STTError("INTERNAL") from None
        finally:
            reader.close()
            if child.is_alive():
                child.terminate()
            child.join(2)
            if child.is_alive():
                child.kill()
                child.join()
