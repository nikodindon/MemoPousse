import hashlib
import json
import os
from dataclasses import dataclass, field
from pathlib import Path

from app.ai.config import AISettings, flag


@dataclass(frozen=True)
class STTSettings:
    enabled: bool = False
    engine: str = "disabled"
    kind: str = "self_hosted"
    url: str = ""
    model: str = ""
    key: str = field(default="", repr=False)
    timeout: float = 120
    private_gateway: bool = False
    model_path: str = ""
    device: str = "cpu"
    compute_type: str = "int8"
    daily_limit: int = 100
    queue_limit: int = 100
    max_attempts: int = 2

    def __post_init__(self):
        if (
            self.engine not in {"disabled", "litellm", "faster_whisper"}
            or self.kind not in {"self_hosted", "cloud"}
            or not 1 <= self.timeout <= (1200 if self.kind == "self_hosted" else 120)
            or not 1 <= self.daily_limit <= 1000
            or not 1 <= self.queue_limit <= 1000
            or not 1 <= self.max_attempts <= 2
            or len(self.model) > 200
            or any(ord(c) < 32 for c in self.model)
            or self.device not in {"cpu", "cuda"}
            or self.compute_type not in {"int8", "float32", "float16", "int8_float16"}
            or (self.engine == "faster_whisper" and self.kind != "self_hosted")
        ):
            raise ValueError("Invalid STT configuration")

    def network(self):
        return AISettings(
            enabled=self.enabled,
            kind=self.kind,
            url=self.url,
            model=self.model,
            api_key=self.key,
            timeout=self.timeout,
            private_gateway=self.private_gateway,
        )

    @property
    def available(self):
        if not self.enabled or not self.model.strip():
            return False
        if self.engine == "litellm":
            return self.network().available
        return self.engine == "faster_whisper" and bool(self.model_path)

    @property
    def fingerprint(self):
        values = [
            self.engine,
            self.kind,
            self.url,
            self.model,
            hashlib.sha256(self.key.encode()).hexdigest(),
            float(self.timeout),
            self.private_gateway,
            self.model_path,
            self.device,
            self.compute_type,
        ]
        return hashlib.sha256(json.dumps(values).encode()).hexdigest()

    @classmethod
    def from_environment(cls):
        if not flag("MEMOPOUSSE_STT_ENABLED"):
            return cls()
        key_file = os.environ.get("MEMOPOUSSE_STT_KEY_FILE", "")
        return cls(
            enabled=flag("MEMOPOUSSE_STT_ENABLED"),
            engine=os.environ.get("MEMOPOUSSE_STT_ENGINE", "disabled"),
            kind=os.environ.get("MEMOPOUSSE_STT_KIND", "self_hosted"),
            url=os.environ.get("MEMOPOUSSE_STT_URL", ""),
            model=os.environ.get("MEMOPOUSSE_STT_MODEL", ""),
            key=Path(key_file).read_text().strip()
            if key_file
            else os.environ.get("MEMOPOUSSE_STT_KEY", ""),
            timeout=float(os.environ.get("MEMOPOUSSE_STT_TIMEOUT", "120")),
            private_gateway=flag("MEMOPOUSSE_STT_PRIVATE_GATEWAY"),
            model_path=os.environ.get("MEMOPOUSSE_STT_MODEL_PATH", ""),
            device=os.environ.get("MEMOPOUSSE_STT_DEVICE", "cpu"),
            compute_type=os.environ.get("MEMOPOUSSE_STT_COMPUTE_TYPE", "int8"),
            daily_limit=int(os.environ.get("MEMOPOUSSE_STT_DAILY_LIMIT", "100")),
            queue_limit=int(os.environ.get("MEMOPOUSSE_STT_QUEUE_LIMIT", "100")),
            max_attempts=int(os.environ.get("MEMOPOUSSE_STT_MAX_ATTEMPTS", "2")),
        )
