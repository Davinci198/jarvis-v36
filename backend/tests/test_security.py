"""Tests for SSRF protection and bounded fetching."""
import socket

import pytest

import security
from security import FetchError, UnsafeURLError, safe_get, validate_public_url


class FakeResponse:
    def __init__(self, status_code=200, content=b"", headers=None):
        self.status_code = status_code
        self.headers = headers or {}
        self._content = content
        self.encoding = "utf-8"
        self.closed = False

    @property
    def content(self):
        return self._content

    def iter_content(self, chunk_size=65536):
        for i in range(0, len(self._content), chunk_size):
            yield self._content[i : i + chunk_size]

    def close(self):
        self.closed = True


@pytest.mark.parametrize(
    "url",
    [
        "file:///etc/passwd",
        "ftp://example.com/x",
        "gopher://example.com/",
        "http://localhost/x",
        "http://sub.localhost/x",
        "http://127.0.0.1/x",
        "http://10.0.0.5/x",
        "http://172.16.0.1/x",
        "http://192.168.1.1/x",
        "http://169.254.169.254/latest/meta-data",
        "http://[::1]/x",
        "http://0.0.0.0/x",
        "http://metadata.google.internal/x",
        "http://something.local/x",
        "not a url",
        "",
    ],
)
def test_blocks_unsafe_urls(url):
    with pytest.raises(UnsafeURLError):
        validate_public_url(url)


def test_allows_public_ip_and_https():
    assert validate_public_url("https://93.184.216.34/playlist.m3u") == "https://93.184.216.34/playlist.m3u"
    assert validate_public_url("http://example.invalid/x") == "http://example.invalid/x"


def test_blocks_hostname_resolving_to_private(monkeypatch):
    def fake_getaddrinfo(host, port, type=None):
        return [(socket.AF_INET, socket.SOCK_STREAM, 6, "", ("10.1.2.3", port))]

    monkeypatch.setattr(security.socket, "getaddrinfo", fake_getaddrinfo)
    with pytest.raises(UnsafeURLError):
        validate_public_url("http://rebind.example/x")


def test_allow_private_urls_env(monkeypatch):
    monkeypatch.setenv("ALLOW_PRIVATE_URLS", "1")
    assert validate_public_url("http://192.168.1.50:8000/p.m3u").startswith("http://192.168.1.50")
    monkeypatch.setenv("ALLOW_PRIVATE_URLS", "0")
    with pytest.raises(UnsafeURLError):
        validate_public_url("http://192.168.1.50:8000/p.m3u")


def test_safe_get_follows_public_redirect_and_returns_content(monkeypatch):
    calls = []

    def fake_get(url, **kwargs):
        calls.append(url)
        if len(calls) == 1:
            return FakeResponse(302, headers={"Location": "/final.m3u"})
        return FakeResponse(200, content=b"#EXTM3U\n")

    monkeypatch.setattr(security, "_http_get", fake_get)
    response = safe_get("https://93.184.216.34/start", timeout=5)
    assert response.content == b"#EXTM3U\n"
    assert calls == ["https://93.184.216.34/start", "https://93.184.216.34/final.m3u"]


def test_safe_get_blocks_redirect_to_private_ip(monkeypatch):
    monkeypatch.setattr(
        security,
        "_http_get",
        lambda url, **kw: FakeResponse(302, headers={"Location": "http://127.0.0.1/secret"}),
    )
    with pytest.raises(UnsafeURLError):
        safe_get("https://93.184.216.34/start")


def test_safe_get_rejects_oversize_body(monkeypatch):
    monkeypatch.setattr(security, "_http_get", lambda url, **kw: FakeResponse(200, content=b"x" * 2048))
    with pytest.raises(FetchError):
        safe_get("https://93.184.216.34/big", max_bytes=1024)


def test_safe_get_reports_http_errors(monkeypatch):
    monkeypatch.setattr(security, "_http_get", lambda url, **kw: FakeResponse(500, content=b"oops"))
    with pytest.raises(FetchError):
        safe_get("https://93.184.216.34/broken")


def test_safe_get_retries_503_then_succeeds(monkeypatch):
    responses = [FakeResponse(503), FakeResponse(200, content=b"ok")]
    calls = []
    sleeps = []

    def fake_get(url, **kwargs):
        calls.append(url)
        return responses[len(calls) - 1]

    monkeypatch.setattr(security, "_http_get", fake_get)
    monkeypatch.setattr(security, "_sleep", lambda seconds: sleeps.append(seconds))
    response = safe_get("https://93.184.216.34/flaky", backoff_seconds=0.5)
    assert response.content == b"ok"
    assert len(calls) == 2
    assert sleeps == [0.5]


def test_safe_get_gives_up_after_retries(monkeypatch):
    calls = []
    monkeypatch.setattr(security, "_http_get", lambda url, **kw: calls.append(url) or FakeResponse(503))
    monkeypatch.setattr(security, "_sleep", lambda seconds: None)
    with pytest.raises(FetchError, match="503"):
        safe_get("https://93.184.216.34/down", backoff_seconds=0.1)
    assert len(calls) == security.DEFAULT_RETRIES + 1


def test_retry_after_header_is_capped():
    response = FakeResponse(503, headers={"Retry-After": "60"})
    assert security._retry_delay(response, 0, 1.0) == security.MAX_RETRY_DELAY_SECONDS
    response = FakeResponse(503, headers={"Retry-After": "2"})
    assert security._retry_delay(response, 0, 1.0) == 2.0


def test_safe_get_reports_too_many_redirects(monkeypatch):
    monkeypatch.setattr(
        security,
        "_http_get",
        lambda url, **kw: FakeResponse(302, headers={"Location": "https://93.184.216.34/again"}),
    )
    with pytest.raises(FetchError):
        safe_get("https://93.184.216.34/loop", max_redirects=2)
