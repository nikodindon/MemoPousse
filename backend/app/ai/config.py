"""Administrator-owned provider configuration. No URL is taken from capture data."""

import hashlib
import ipaddress
import json
import os
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit


def flag(name: str, default: bool = False) -> bool:
    value = os.environ.get(name, str(default)).lower()
    if value not in {"true", "false"}:
        raise ValueError("Boolean configuration must be true or false")
    return value == "true"


@dataclass(frozen=True)
class AISettings:
    enabled: bool = False
    kind: str = "disabled"
    url: str = ""
    model: str = ""
    api_key: str = field(default="", repr=False)
    timeout: float = 30
    temperature: float = 0
    max_tokens: int = 2048
    max_attempts: int = 2
    daily_attempt_limit: int = 100
    queue_limit: int = 100
    json_mode: bool = False
    private_gateway: bool = False
    tailscale_http_address: str = ""

    def __post_init__(self):
        if not (
            self.kind in {"disabled", "self_hosted", "cloud"}
            and 1 <= self.timeout <= (1200 if self.kind == "self_hosted" else 120)
            and 0 <= self.temperature <= 2
            and 128 <= self.max_tokens <= 8192
            and 1 <= self.max_attempts <= 2
            and 1 <= self.daily_attempt_limit <= 1000
            and 1 <= self.queue_limit <= 1000
            and len(self.model) <= 200
            and all(33 <= ord(c) <= 126 for c in self.api_key)
        ):
            raise ValueError("Invalid AI configuration")
        if self.tailscale_http_address:
            try:
                address = ipaddress.IPv4Address(self.tailscale_http_address)
            except ValueError:
                raise ValueError("Invalid Tailscale HTTP address") from None
            if (
                address not in ipaddress.IPv4Network("100.64.0.0/10")
                or str(address) == "100.100.100.200"
                or self.kind != "self_hosted"
            ):
                raise ValueError("Invalid Tailscale HTTP address")

    def endpoint(self) -> str:
        if len(self.url) > 2048 or any(c in self.url for c in "\\%\r\n\t"):
            raise ValueError("Invalid provider URL")
        value = urlsplit(self.url)
        if (
            not value.hostname
            or value.username is not None
            or value.password is not None
            or value.query
            or value.fragment
            or value.scheme not in {"https", "http"}
            or (value.scheme == "http" and self.kind != "self_hosted" and not self.private_gateway)
            or (value.port is not None and not 1 <= value.port <= 65535)
            or any(c.isspace() for c in self.url)
            or not value.path.isascii()
            or (self.tailscale_http_address and value.hostname != self.tailscale_http_address)
        ):
            raise ValueError("Invalid provider URL")
        return urlunsplit((value.scheme, value.netloc.lower(), value.path.rstrip("/"), "", ""))

    @property
    def available(self) -> bool:
        try:
            self.endpoint()
            return self.enabled and self.kind != "disabled" and bool(self.model.strip())
        except ValueError:
            return False

    @property
    def fingerprint(self) -> str:
        # Includes identity and cost/security parameters; the API never exposes the key.
        values = [
            self.url,
            self.model,
            self.kind,
            hashlib.sha256(self.api_key.encode()).hexdigest(),
            float(self.timeout),
            float(self.temperature),
            self.max_tokens,
            self.max_attempts,
            self.json_mode,
            self.private_gateway,
        ]
        # Keep existing consent fingerprints unchanged when the exception is absent.
        if self.tailscale_http_address:
            values.append(self.tailscale_http_address)
        return hashlib.sha256(json.dumps(values).encode()).hexdigest()

    @classmethod
    def from_environment(cls):
        key_file = os.environ.get("MEMOPOUSSE_AI_KEY_FILE", "")
        key = (
            Path(key_file).read_text().strip()
            if key_file
            else os.environ.get("MEMOPOUSSE_AI_KEY", "")
        )
        return cls(
            enabled=flag("MEMOPOUSSE_AI_ENABLED"),
            kind=os.environ.get("MEMOPOUSSE_AI_KIND", "disabled"),
            url=os.environ.get("MEMOPOUSSE_AI_URL", ""),
            model=os.environ.get("MEMOPOUSSE_AI_MODEL", ""),
            api_key=key,
            timeout=float(os.environ.get("MEMOPOUSSE_AI_TIMEOUT", "30")),
            temperature=float(os.environ.get("MEMOPOUSSE_AI_TEMPERATURE", "0")),
            max_tokens=int(os.environ.get("MEMOPOUSSE_AI_MAX_TOKENS", "2048")),
            max_attempts=int(os.environ.get("MEMOPOUSSE_AI_MAX_ATTEMPTS", "2")),
            daily_attempt_limit=int(os.environ.get("MEMOPOUSSE_AI_DAILY_ATTEMPTS", "100")),
            queue_limit=int(os.environ.get("MEMOPOUSSE_AI_QUEUE_LIMIT", "100")),
            json_mode=flag("MEMOPOUSSE_AI_JSON_MODE"),
            private_gateway=flag("MEMOPOUSSE_AI_PRIVATE_GATEWAY"),
            tailscale_http_address=os.environ.get("MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS", ""),
        )
