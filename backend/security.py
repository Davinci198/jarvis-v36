"""Outbound HTTP safety helpers: SSRF protection and bounded downloads."""
from __future__ import annotations

import ipaddress
import os
import socket
import time
from typing import Dict, Optional
from urllib.parse import urljoin, urlparse

import requests

MAX_PLAYLIST_BYTES = 5 * 1024 * 1024
DEFAULT_TIMEOUT = 15
MAX_REDIRECTS = 5
DEFAULT_USER_AGENT = "VLC/3.0.18 LibVLC/3.0.18"
RETRYABLE_STATUSES = {429, 502, 503, 504}
DEFAULT_RETRIES = 2
DEFAULT_BACKOFF_SECONDS = 1.0
MAX_RETRY_DELAY_SECONDS = 5.0

_BLOCKED_HOSTNAMES = {"localhost", "metadata.google.internal"}
_BLOCKED_SUFFIXES = (".localhost", ".local", ".internal", ".home.arpa")


class UnsafeURLError(ValueError):
    """The URL points somewhere it must not (private network, bad scheme...)."""


class FetchError(RuntimeError):
    """The remote server could not be reached or returned an error."""


def allow_private_urls() -> bool:
    return os.environ.get("ALLOW_PRIVATE_URLS", "").strip().lower() in {"1", "true", "yes"}


def _is_public_ip(ip_str: str) -> bool:
    ip = ipaddress.ip_address(ip_str)
    if isinstance(ip, ipaddress.IPv6Address) and ip.ipv4_mapped is not None:
        ip = ip.ipv4_mapped
    return (
        ip.is_global
        and not ip.is_private
        and not ip.is_loopback
        and not ip.is_link_local
        and not ip.is_multicast
        and not ip.is_reserved
        and not ip.is_unspecified
    )


def validate_public_url(url: str) -> str:
    """Validate an outbound URL and return it stripped.

    Blocks non-http(s) schemes, local hostnames and private/reserved IPs
    (including hostnames that resolve to them). DNS failures are left for
    the actual request to report as a gateway error.
    """
    if not isinstance(url, str) or not url.strip():
        raise UnsafeURLError("URL is empty")
    url = url.strip()
    if len(url) > 4096:
        raise UnsafeURLError("URL is too long")
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https"):
        raise UnsafeURLError("Only http and https URLs are allowed")
    host = parsed.hostname
    if not host:
        raise UnsafeURLError("URL has no host")
    host_l = host.lower().rstrip(".")
    if host_l in _BLOCKED_HOSTNAMES or host_l.endswith(_BLOCKED_SUFFIXES):
        raise UnsafeURLError("Host is not allowed")
    try:
        port = parsed.port or (443 if parsed.scheme == "https" else 80)
    except ValueError as exc:
        raise UnsafeURLError("Invalid port in URL") from exc
    if port < 1 or port > 65535:
        raise UnsafeURLError("Invalid port in URL")

    try:
        ipaddress.ip_address(host_l.strip("[]"))
        is_literal_ip = True
    except ValueError:
        is_literal_ip = False

    if allow_private_urls():
        return url

    if is_literal_ip:
        if not _is_public_ip(host_l.strip("[]")):
            raise UnsafeURLError("Private or reserved IP addresses are not allowed")
        return url

    try:
        infos = socket.getaddrinfo(host_l, port, type=socket.SOCK_STREAM)
    except socket.gaierror:
        return url
    for info in infos:
        addr = info[4][0]
        try:
            if not _is_public_ip(addr):
                raise UnsafeURLError("Host resolves to a private or reserved address")
        except ValueError:
            raise UnsafeURLError("Host resolved to an invalid address")
    return url


def _http_get(url: str, **kwargs) -> requests.Response:
    """Indirection point for tests."""
    return requests.get(url, **kwargs)


def _sleep(seconds: float) -> None:
    """Indirection point for tests."""
    time.sleep(seconds)


def _retry_delay(response: requests.Response, attempt: int, backoff_seconds: float) -> float:
    retry_after = response.headers.get("Retry-After", "")
    if retry_after.isdigit():
        return min(float(retry_after), MAX_RETRY_DELAY_SECONDS)
    return min(backoff_seconds * (2 ** attempt), MAX_RETRY_DELAY_SECONDS)


def _open_with_redirects(
    url: str,
    headers: Dict[str, str],
    timeout: float,
    max_redirects: int,
) -> requests.Response:
    current = validate_public_url(url)
    response: Optional[requests.Response] = None
    for hop in range(max_redirects + 1):
        try:
            response = _http_get(
                current,
                headers=headers,
                timeout=timeout,
                stream=True,
                allow_redirects=False,
            )
        except requests.RequestException as exc:
            raise FetchError(str(exc)) from exc
        if response.status_code in (301, 302, 303, 307, 308) and response.headers.get("Location"):
            if hop >= max_redirects:
                try:
                    response.close()
                except Exception:
                    pass
                raise FetchError("Too many redirects")
            location = urljoin(current, response.headers["Location"])
            try:
                response.close()
            except Exception:
                pass
            if not location.lower().startswith(("http://", "https://")):
                raise UnsafeURLError("Redirect to an unsupported scheme")
            current = validate_public_url(location)
            continue
        return response
    raise FetchError("Too many redirects")


def safe_get(
    url: str,
    *,
    headers: Optional[Dict[str, str]] = None,
    timeout: float = DEFAULT_TIMEOUT,
    max_bytes: int = MAX_PLAYLIST_BYTES,
    max_redirects: int = MAX_REDIRECTS,
    retries: int = DEFAULT_RETRIES,
    backoff_seconds: float = DEFAULT_BACKOFF_SECONDS,
) -> requests.Response:
    """GET a URL with SSRF validation on every redirect hop, a size cap and
    retry with backoff for transient upstream 429/502/503/504 responses."""
    request_headers = {"User-Agent": DEFAULT_USER_AGENT}
    if headers:
        request_headers.update(headers)
    for attempt in range(retries + 1):
        response = _open_with_redirects(url, request_headers, timeout, max_redirects)
        try:
            if response.status_code in RETRYABLE_STATUSES and attempt < retries:
                delay = _retry_delay(response, attempt, backoff_seconds)
                try:
                    response.close()
                except Exception:
                    pass
                _sleep(delay)
                continue
            if response.status_code >= 400:
                raise FetchError(f"Upstream returned HTTP {response.status_code}")
            data = bytearray()
            for chunk in response.iter_content(chunk_size=64 * 1024):
                if not chunk:
                    continue
                data.extend(chunk)
                if len(data) > max_bytes:
                    raise FetchError("Response exceeds the size limit")
            response._content = bytes(data)  # type: ignore[attr-defined]
            response._content_consumed = True  # type: ignore[attr-defined]
            return response
        finally:
            try:
                response.close()
            except Exception:
                pass
    raise FetchError("Upstream failed after retries")


def response_text(response: requests.Response) -> str:
    """Decode a response body, preferring UTF-8 over requests' latin-1 guess."""
    raw = response.content
    candidates = []
    enc = (response.encoding or "").lower()
    if enc and enc not in ("iso-8859-1", "latin-1"):
        candidates.append(response.encoding)
    candidates.extend(["utf-8-sig", "utf-8", "cp1252"])
    for candidate in candidates:
        if not candidate:
            continue
        try:
            return raw.decode(candidate)
        except (UnicodeDecodeError, LookupError):
            continue
    return raw.decode("utf-8", errors="replace")
