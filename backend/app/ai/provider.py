"""Minimal OpenAI-compatible transport. No SDK, proxy inheritance, redirect or logging."""

import http.client
import ipaddress
import json
import multiprocessing
import socket
import ssl
import time
from dataclasses import dataclass, field
from urllib.parse import urlsplit

from app.ai.config import AISettings
from app.ai.models import strict_json
from app.ai.prompt import messages

MAX_RESPONSE = 262144
TEMPORARY = {"TIMEOUT", "UNAVAILABLE", "RATE_LIMIT", "INVALID_OUTPUT", "TRUNCATED", "EMPTY"}


class ProviderError(Exception):
    def __init__(self, code: str, diagnostics=None):
        self.code = code
        self.diagnostics = diagnostics or {}
        super().__init__(code)  # Only a fixed code crosses logging/API boundaries.


@dataclass
class Completion:
    content: str
    input_tokens: int | None = None
    output_tokens: int | None = None
    diagnostics: dict = field(default_factory=dict, repr=False)


def permitted(
    address: str,
    kind: str,
    scheme: str,
    private_gateway: bool = False,
    tailscale_http_address: str = "",
) -> bool:
    ip = ipaddress.ip_address(address)
    if ip.version == 6 and ip.ipv4_mapped:
        ip = ip.ipv4_mapped
    if (
        ip.is_link_local
        or ip.is_multicast
        or ip.is_unspecified
        or (ip.is_reserved and not ip.is_loopback)
        or (ip.version == 4 and ip in ipaddress.ip_network("0.0.0.0/8"))
        or str(ip) in {"168.63.129.16", "100.100.100.200", "fd00:ec2::254", "fd20:ce::254"}
    ):
        return False
    if scheme == "http":
        if kind == "self_hosted" and tailscale_http_address:
            return (
                str(ip) == tailscale_http_address
                and ip.version == 4
                and ip in ipaddress.IPv4Network("100.64.0.0/10")
            )
        return (kind == "self_hosted" or private_gateway) and (ip.is_loopback or ip.is_private)
    if kind == "cloud" and not private_gateway:
        return ip.is_global
    return True  # Explicit self-hosted HTTPS, including private/Tailscale destinations.


def _request(
    settings: AISettings,
    source: str,
    language: str,
    repair: bool,
    prompt_messages=None,
    single_attempt=False,
    request_started=None,
) -> Completion:
    try:
        url = urlsplit(settings.endpoint())
    except ValueError:
        raise ProviderError("CONFIGURATION") from None
    if not settings.available:
        raise ProviderError("CONFIGURATION")
    deadline = time.monotonic() + settings.timeout
    port = url.port or (443 if url.scheme == "https" else 80)
    try:
        addresses = socket.getaddrinfo(url.hostname, port, type=socket.SOCK_STREAM)
    except OSError:
        raise ProviderError("UNAVAILABLE") from None
    if time.monotonic() >= deadline:
        raise ProviderError("TIMEOUT")
    if not addresses or any(
        not permitted(
            row[4][0],
            settings.kind,
            url.scheme,
            settings.private_gateway,
            settings.tailscale_http_address,
        )
        for row in addresses
    ):
        raise ProviderError("DESTINATION")

    class PinnedConnection(http.client.HTTPConnection):
        def connect(self):
            family, socktype, protocol, _, address = addresses[0]
            self.sock = socket.socket(family, socktype, protocol)
            self.sock.settimeout(max(0.01, deadline - time.monotonic()))
            self.sock.connect(address)  # The checked numeric address; no second DNS lookup.
            if url.scheme == "https":
                self.sock.settimeout(max(0.01, deadline - time.monotonic()))
                self.sock = ssl.create_default_context().wrap_socket(
                    self.sock, server_hostname=url.hostname
                )

    connection = PinnedConnection(url.hostname, port, timeout=settings.timeout)
    payload = {
        "model": settings.model,
        "messages": messages(source, language, repair)
        if prompt_messages is None
        else prompt_messages,
        "temperature": settings.temperature,
        "max_tokens": settings.max_tokens,
        "stream": False,
    }
    if settings.json_mode:
        payload["response_format"] = {"type": "json_object"}
    headers = {"Content-Type": "application/json", "Accept": "application/json"}
    diagnostics = {}
    if single_attempt:
        headers["x-litellm-num-retries"] = "0"
        headers["x-litellm-timeout"] = str(settings.timeout)
    if settings.api_key:
        headers["Authorization"] = "Bearer " + settings.api_key
    try:
        connection.request(
            "POST",
            url.path + "/chat/completions",
            json.dumps(payload, ensure_ascii=False).encode(),
            headers,
        )
        if single_attempt:
            diagnostics["request_sent_at"] = time.monotonic()
            if request_started is not None:
                request_started()
        response = connection.getresponse()
        if single_attempt:
            diagnostics.update(http_status=response.status, response_received_at=time.monotonic())
            for key in (
                "x-litellm-model-id",
                "x-litellm-response-cost",
                "x-litellm-attempted-retries",
                "x-litellm-attempted-fallbacks",
            ):
                value = response.getheader(key)
                if value is not None and len(value) <= 200:
                    diagnostics[key] = value
        if response.status == 429:
            raise ProviderError("RATE_LIMIT")
        if response.status in {408, 425} or response.status >= 500:
            raise ProviderError("UNAVAILABLE")
        if response.status in {401, 403}:
            raise ProviderError("PROVIDER_AUTH")
        if 300 <= response.status < 400:
            raise ProviderError("REDIRECT")
        if response.status != 200:
            raise ProviderError("MODEL_OR_REQUEST")
        chunks = bytearray()
        while len(chunks) <= MAX_RESPONSE:
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise ProviderError("TIMEOUT")
            # The supervisor also enforces an absolute deadline, including DNS/TLS/read.
            if connection.sock is not None:
                connection.sock.settimeout(remaining)
            data = response.read1(min(4096, MAX_RESPONSE + 1 - len(chunks)))
            if not data:
                break
            chunks.extend(data)
        if len(chunks) > MAX_RESPONSE:
            raise ProviderError("INVALID_OUTPUT")
        if response.length is not None and response.length > 0:
            raise ProviderError("TRUNCATED")
        data = strict_json(chunks)
        choice = data["choices"][0]
        message = choice["message"]
        if single_attempt:
            for name, value in {
                "model": data.get("model"),
                "provider": data.get("provider"),
                "finish_reason": choice.get("finish_reason"),
                "generation_id": data.get("id"),
            }.items():
                if isinstance(value, str) and len(value) <= 200:
                    diagnostics[name] = value
            usage_data = data.get("usage") or {}
            for name in ("prompt_tokens", "completion_tokens", "total_tokens"):
                value = usage_data.get(name)
                if type(value) is int and 0 <= value <= 10_000_000:
                    diagnostics[name] = value
        if message.get("refusal"):
            raise ProviderError("REFUSAL")
        if choice.get("finish_reason") != "stop":
            raise ProviderError("TRUNCATED")
        content = message.get("content")
        if not isinstance(content, str) or not content.strip():
            raise ProviderError("EMPTY")
        usage = data.get("usage") or {}

        def tokens(key):
            value = usage.get(key)
            return value if type(value) is int and 0 <= value <= 10_000_000 else None

        return Completion(
            content, tokens("prompt_tokens"), tokens("completion_tokens"), diagnostics
        )
    except ProviderError as error:
        error.diagnostics = diagnostics
        raise
    except ssl.SSLError:
        raise ProviderError("TLS", diagnostics) from None
    except TimeoutError:
        raise ProviderError("TIMEOUT", diagnostics) from None
    except (OSError, http.client.HTTPException):
        raise ProviderError("UNAVAILABLE", diagnostics) from None
    except (ValueError, KeyError, IndexError, TypeError):
        raise ProviderError("INVALID_OUTPUT", diagnostics) from None
    finally:
        connection.close()


def _child(pipe, settings, source, language, repair, prompt_messages=None, single_attempt=False):
    try:
        result = _request(
            settings,
            source,
            language,
            repair,
            prompt_messages,
            single_attempt,
            (lambda: pipe.send(("REQUEST_SENT", None))) if single_attempt else None,
        )
        pipe.send(("OK", result))
    except ProviderError as error:
        pipe.send((error.code, error.diagnostics))
    except Exception:
        pipe.send(("INTERNAL", None))
    finally:
        pipe.close()


class OpenAIAdapter:
    def __init__(self, settings: AISettings, *, single_attempt: bool = False):
        self.settings = settings
        self.single_attempt = single_attempt

    def complete(
        self,
        source: str,
        language: str,
        repair: bool = False,
        *,
        prompt_messages=None,
        on_request_sent=None,
    ) -> Completion:
        # A supervised, short-lived I/O process bounds even a blocked system DNS resolver.
        # The HTTP API never starts this process; only the separate durable worker does.
        context = multiprocessing.get_context("spawn")
        reader, writer = context.Pipe(duplex=False)
        child = context.Process(
            target=_child,
            args=(
                writer,
                self.settings,
                source,
                language,
                repair,
                prompt_messages,
                self.single_attempt,
            ),
        )
        child.start()
        writer.close()
        try:
            deadline = time.monotonic() + self.settings.timeout + 2
            while True:
                if not reader.poll(max(0, deadline - time.monotonic())):
                    raise ProviderError("TIMEOUT")
                code, result = reader.recv()
                if code == "REQUEST_SENT":
                    if on_request_sent is not None:
                        on_request_sent()
                    continue
                if code != "OK":
                    raise ProviderError(code, result)
                return result
        except EOFError:
            raise ProviderError("INTERNAL") from None
        finally:
            reader.close()
            if child.is_alive():
                child.terminate()
            child.join(timeout=2)
            if child.is_alive():
                child.kill()
                child.join()
