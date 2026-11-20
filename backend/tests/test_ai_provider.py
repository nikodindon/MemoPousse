import json
import socket
import ssl
import subprocess
import threading
import time
from dataclasses import replace
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

from app.ai.config import AISettings
from app.ai.provider import OpenAIAdapter, ProviderError, _request, permitted


@pytest.fixture
def provider():
    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            server.calls += 1
            server.path = self.path
            server.authorization = self.headers.get("Authorization")
            server.retry_header = self.headers.get("x-litellm-num-retries")
            server.timeout_header = self.headers.get("x-litellm-timeout")
            server.payload = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if server.delay:
                time.sleep(server.delay)
            self.send_response(server.code)
            for name, value in server.headers.items():
                self.send_header(name, value)
            self.send_header("Content-Length", str(len(server.body)))
            self.end_headers()
            try:
                self.wfile.write(server.body)
            except (BrokenPipeError, ConnectionResetError):
                pass

        def log_message(self, *_):
            pass  # Never print request bodies or credentials, even for synthetic tests.

    server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    server.calls, server.code, server.delay, server.headers = 0, 200, 0, {}
    server.body = json.dumps(
        {
            "choices": [{"finish_reason": "stop", "message": {"content": "{}"}}],
            "usage": {"prompt_tokens": 10, "completion_tokens": 2},
        }
    ).encode()
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    settings = AISettings(
        enabled=True,
        kind="self_hosted",
        url=f"http://127.0.0.1:{server.server_port}/v1",
        model="synthetic",
    )
    yield server, settings
    server.shutdown()
    server.server_close()
    thread.join(timeout=2)


def test_real_wire_request_supports_optional_key_and_json_mode(provider):
    server, settings = provider
    result = _request(settings, "Source privée synthétique 🌱", "fr", False)
    assert result.content == "{}" and result.input_tokens == 10 and result.output_tokens == 2
    assert server.path == "/v1/chat/completions" and server.authorization is None
    assert server.payload["model"] == "synthetic" and server.payload["stream"] is False
    assert "response_format" not in server.payload and "tools" not in server.payload
    assert server.payload["messages"][0]["role"] == "system"
    assert "Source privée synthétique" not in server.payload["messages"][0]["content"]
    _request(replace(settings, api_key="synthetic-key", json_mode=True), "x", "fr", True)
    assert server.payload["response_format"] == {"type": "json_object"}
    assert server.authorization == "Bearer synthetic-key"


@pytest.mark.parametrize(
    "status,code",
    [
        (401, "PROVIDER_AUTH"),
        (403, "PROVIDER_AUTH"),
        (429, "RATE_LIMIT"),
        (500, "UNAVAILABLE"),
        (503, "UNAVAILABLE"),
        (404, "MODEL_OR_REQUEST"),
        (400, "MODEL_OR_REQUEST"),
        (302, "REDIRECT"),
        (307, "REDIRECT"),
    ],
)
def test_http_failures_are_classified_without_raw_body(provider, status, code):
    server, settings = provider
    server.code, server.body = status, b"synthetic private error payload"
    with pytest.raises(ProviderError) as raised:
        _request(settings, "x", "fr", False)
    assert str(raised.value) == code


@pytest.mark.parametrize(
    "response,code",
    [
        (b"bad json", "INVALID_OUTPUT"),
        (b"{}", "INVALID_OUTPUT"),
        (
            json.dumps(
                {"choices": [{"finish_reason": "length", "message": {"content": "{}"}}]}
            ).encode(),
            "TRUNCATED",
        ),
        (
            json.dumps(
                {"choices": [{"finish_reason": "stop", "message": {"content": ""}}]}
            ).encode(),
            "EMPTY",
        ),
        (
            json.dumps(
                {
                    "choices": [
                        {"finish_reason": "stop", "message": {"refusal": "no", "content": "{}"}}
                    ]
                }
            ).encode(),
            "REFUSAL",
        ),
        (b" " * 262145, "INVALID_OUTPUT"),
    ],
)
def test_malformed_refused_truncated_empty_and_oversized_responses(provider, response, code):
    server, settings = provider
    server.body = response
    with pytest.raises(ProviderError) as raised:
        _request(settings, "x", "fr", False)
    assert raised.value.code == code


def test_redirect_never_reaches_another_origin(provider):
    server, settings = provider
    server.code = 302
    server.headers = {"Location": "http://127.0.0.1:1/steal"}
    with pytest.raises(ProviderError, match="REDIRECT"):
        _request(replace(settings, api_key="synthetic-key"), "x", "fr", False)
    assert server.calls == 1


def test_supervisor_bounds_entire_call_and_reaps_child(provider):
    server, settings = provider
    server.delay = 5
    start = time.monotonic()
    with pytest.raises(ProviderError, match="TIMEOUT"):
        OpenAIAdapter(replace(settings, timeout=1)).complete("synthetic", "fr")
    assert time.monotonic() - start < 4


def test_checked_dns_address_is_pinned(provider, monkeypatch):
    _, settings = provider
    original = socket.getaddrinfo
    calls = []

    def resolve(*args, **kwargs):
        calls.append(args[0])
        return original(*args, **kwargs)

    monkeypatch.setattr(socket, "getaddrinfo", resolve)
    _request(settings, "x", "fr", False)
    assert calls == ["127.0.0.1"]


@pytest.mark.parametrize(
    "address",
    [
        "169.254.169.254",
        "100.100.100.200",
        "168.63.129.16",
        "0.0.0.0",
        "0.0.0.1",
        "224.0.0.1",
        "::ffff:169.254.169.254",
        "fd00:ec2::254",
        "fd20:ce::254",
    ],
)
def test_forbidden_destinations_are_rejected_before_request(provider, monkeypatch, address):
    server, settings = provider
    monkeypatch.setattr(
        socket,
        "getaddrinfo",
        lambda *_args, **_kwargs: [
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", (address, server.server_port))
        ],
    )
    with pytest.raises(ProviderError, match="DESTINATION"):
        _request(settings, "x", "fr", False)
    assert server.calls == 0


@pytest.mark.parametrize(
    "url",
    [
        "http://user:password@127.0.0.1/v1",
        "ftp://127.0.0.1/v1",
        "http://127.0.0.1:0/v1",
        "http://127.0.0.1/v1?key=secret",
        "http://127.0.0.1/v1#fragment",
        "http://127.0.0.1/%2f",
        "http://127.0.0.1\\evil",
        "http://127.0.0.1/\n",
    ],
)
def test_provider_url_validation(url):
    settings = AISettings(enabled=True, kind="self_hosted", model="synthetic", url=url)
    assert settings.available is False


def test_cloud_requires_public_https_but_private_local_services_are_explicit():
    assert permitted("127.0.0.1", "self_hosted", "http")
    assert permitted("::1", "self_hosted", "http")
    assert permitted("192.168.1.2", "self_hosted", "http")
    assert permitted("100.64.1.2", "self_hosted", "https")
    assert not permitted("127.0.0.1", "cloud", "https")
    assert not permitted("93.184.216.34", "self_hosted", "http")
    assert not permitted("93.184.216.34", "cloud", "http")
    assert permitted("93.184.216.34", "cloud", "https")


def test_invalid_tls_certificate_is_never_accepted(provider, tmp_path):
    server, settings = provider
    key, cert = tmp_path / "key.pem", tmp_path / "cert.pem"
    subprocess.run(
        [
            "openssl",
            "req",
            "-x509",
            "-newkey",
            "rsa:2048",
            "-nodes",
            "-days",
            "1",
            "-keyout",
            str(key),
            "-out",
            str(cert),
            "-subj",
            "/CN=127.0.0.1",
        ],
        check=True,
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(cert, key)
    server.socket = context.wrap_socket(server.socket, server_side=True)
    with pytest.raises(ProviderError, match="TLS"):
        _request(replace(settings, url=settings.url.replace("http:", "https:")), "x", "fr", False)
    assert server.calls == 0


def test_provider_envelope_with_duplicate_keys_is_rejected(provider):
    server, settings = provider
    server.body = b'{"choices":[],"choices":[{"finish_reason":"stop","message":{"content":"{}"}}]}'
    with pytest.raises(ProviderError, match="INVALID_OUTPUT"):
        _request(settings, "synthetic", "fr", False)


def test_private_cloud_gateway_requires_administrator_opt_in(provider):
    server, settings = provider
    cloud = replace(settings, kind="cloud")
    assert cloud.available is False  # Local HTTP is not silently accepted for cloud mode.
    explicit = replace(cloud, private_gateway=True)
    assert explicit.available is True
    assert _request(explicit, "synthetic", "fr", False).content == "{}"
    assert server.calls == 1
    assert not permitted("169.254.169.254", "cloud", "http", True)
    assert not permitted("fd00:ec2::254", "cloud", "https", True)
    assert not permitted("93.184.216.34", "cloud", "http", True)
    assert permitted("100.64.1.2", "cloud", "https", True)


@pytest.mark.parametrize("address", ["100.64.0.0", "100.91.114.49", "100.127.255.255"])
def test_tailscale_http_requires_exact_administrative_address(address):
    assert not permitted(address, "self_hosted", "http")
    assert permitted(address, "self_hosted", "http", tailscale_http_address=address)
    assert not permitted(address, "self_hosted", "http", tailscale_http_address="100.64.1.2")
    assert not permitted(address, "cloud", "http", tailscale_http_address=address)
    assert not permitted(address, "cloud", "http", True, address)
    assert not permitted(address, "cloud", "https")


@pytest.mark.parametrize(
    "address",
    ["100.63.255.255", "100.128.0.0", "100.100.100.200", "169.254.169.254", "93.184.216.34"],
)
def test_tailscale_opt_in_cannot_authorize_metadata_or_outside_range(address):
    assert not permitted(address, "self_hosted", "http", tailscale_http_address=address)
    with pytest.raises(ValueError, match="Tailscale"):
        AISettings(kind="self_hosted", tailscale_http_address=address)


def test_tailscale_configuration_is_exact_and_in_consent_fingerprint(monkeypatch):
    base = AISettings(
        enabled=True, kind="self_hosted", model="synthetic", url="http://100.91.114.49:8080/v1"
    )
    explicit = replace(base, tailscale_http_address="100.91.114.49")
    assert explicit.available
    assert explicit.fingerprint != base.fingerprint
    assert not replace(explicit, url="http://100.91.114.50:8080/v1").available
    assert not replace(explicit, url="http://another-host/v1").available
    with pytest.raises(ValueError, match="Tailscale"):
        replace(explicit, kind="cloud")
    monkeypatch.setenv("MEMOPOUSSE_AI_KIND", "self_hosted")
    monkeypatch.setenv("MEMOPOUSSE_AI_TAILSCALE_HTTP_ADDRESS", "100.91.114.49")
    assert AISettings.from_environment().tailscale_http_address == "100.91.114.49"


def test_tailscale_opt_in_still_checks_all_dns_answers(provider, monkeypatch):
    server, settings = provider
    settings = replace(
        settings, url="http://100.91.114.49/v1", tailscale_http_address="100.91.114.49"
    )
    monkeypatch.setattr(
        socket,
        "getaddrinfo",
        lambda *_a, **_kw: [
            (socket.AF_INET, socket.SOCK_STREAM, 6, "", (ip, 80))
            for ip in ["100.91.114.49", "100.91.114.50"]
        ],
    )
    with pytest.raises(ProviderError, match="DESTINATION"):
        _request(settings, "synthetic", "fr", False)
    assert server.calls == 0


def test_slow_self_hosted_timeout_is_bounded_without_changing_cloud_limit():
    assert AISettings(kind="self_hosted", timeout=1200).timeout == 1200
    with pytest.raises(ValueError, match="configuration"):
        AISettings(kind="self_hosted", timeout=1201)
    with pytest.raises(ValueError, match="configuration"):
        AISettings(kind="cloud", timeout=121)
    with pytest.raises(ValueError, match="configuration"):
        AISettings(kind="self_hosted", timeout=float("inf"))


@pytest.mark.parametrize("other", ["127.0.0.1", "192.168.1.2", "::1", "100.91.114.50"])
def test_tailscale_numeric_destination_never_rebinds_to_another_allowed_address(other):
    assert not permitted(other, "self_hosted", "http", tailscale_http_address="100.91.114.49")
