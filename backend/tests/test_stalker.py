"""Stalker (MAG) portal client tests against a fake HTTP layer."""
import json
from urllib.parse import parse_qs, urlparse

import pytest

import stalker
from stalker import (
    StalkerError,
    load_stalker,
    normalize_mac,
    normalize_portal,
    resolve_stalker_link,
)


def test_mag_request_headers_from_explicit_mac():
    headers = stalker.mag_request_headers(
        "http://portal.example:8080/get.php?type=m3u_plus",
        "00:1a:79:c0:7a:34",
    )
    assert "Mag200" in headers["User-Agent"]
    assert headers["Referer"] == "http://portal.example:8080/c/"
    assert headers["Cookie"] == "mac=00:1A:79:C0:7A:34; stb_lang=en; timezone=Europe/Bucharest"


def test_mag_request_headers_detects_mac_inside_mangled_url():
    url = (
        "http://portal.example:8080/get.php?username=play&password=live.php"
        "?mac=00:1A:79:C0:7A:34&stream=1&type=m3u_plus"
    )
    headers = stalker.mag_request_headers(url)
    assert "mac=00:1A:79:C0:7A:34" in headers["Cookie"]
    assert headers["Referer"] == "http://portal.example:8080/c/"


def test_mag_request_headers_plain_url_returns_empty():
    assert stalker.mag_request_headers("https://example.com/playlist.m3u") == {}


def test_mag_request_headers_rejects_invalid_explicit_mac():
    with pytest.raises(StalkerError):
        stalker.mag_request_headers("https://example.com/p.m3u", "not-a-mac")


class FakeResp:
    def __init__(self, payload):
        self._raw = json.dumps(payload).encode("utf-8")
        self.content = self._raw
        self.encoding = "utf-8"

    @property
    def text(self):
        return self._raw.decode("utf-8")


class FakePortal:
    """Routes Stalker API calls based on type/action and records requests."""

    def __init__(self):
        self.calls = []
        self.profile = {"id": "42", "status": "0", "expire": "2027-01-01", "blocked": "0"}
        self.token = "TOKEN123"
        self.create_link_error_once = False
        self._link_calls = 0

    def __call__(self, url, **kwargs):
        parsed = urlparse(url)
        query = parse_qs(parsed.query)
        params = {k: v[0] for k, v in query.items()}
        headers = kwargs.get("headers", {})
        self.calls.append({"params": params, "headers": headers, "url": url})
        stype, action = params.get("type"), params.get("action")

        if stype == "stb" and action == "handshake":
            return FakeResp({"js": {"token": self.token}})
        if stype == "stb" and action == "get_profile":
            if not headers.get("Authorization", "").endswith(self.token):
                return FakeResp({"js": {}})
            return FakeResp({"js": self.profile})
        if stype == "account_info" and action == "get_main_info":
            return FakeResp({"js": {"status": "Active", "expire": "2027-01-01", "tariff_plan": "Basic"}})
        if stype == "itv" and action == "get_genres":
            return FakeResp({"js": [{"id": "1", "title": "News"}]})
        if stype == "itv" and action == "get_all_channels":
            return FakeResp({
                "js": {
                    "total_items": 1,
                    "max_page_items": 10,
                    "data": [{
                        "id": "101",
                        "name": "News HD",
                        "cmd": "http://localhost/ch/101",
                        "tv_genre_id": "1",
                        "logo": "/stalker_portal/misc/logo.png",
                    }],
                }
            })
        if stype == "vod" and action == "get_categories":
            return FakeResp({"js": [{"id": "5", "title": "Films"}]})
        if stype == "vod" and action == "get_ordered_list":
            return FakeResp({
                "js": {
                    "total_items": 1,
                    "max_page_items": 10,
                    "data": [{
                        "id": "201",
                        "name": "A Movie",
                        "cmd": "/media/201",
                        "category_id": "5",
                        "screenshot_uri": "http://img.test/201.jpg",
                    }],
                }
            })
        if stype == "series" and action == "get_categories":
            return FakeResp({"js": []})
        if stype == "series" and action == "get_ordered_list":
            return FakeResp({"js": {"data": []}})
        if action == "create_link":
            self._link_calls += 1
            if self.create_link_error_once and self._link_calls == 1:
                return FakeResp({"js": {"error": "expired"}})
            return FakeResp({"js": {"cmd": "ffmpeg http://cdn.test/live/101.m3u8"}})
        raise AssertionError(f"Unexpected Stalker call: {params}")


@pytest.fixture(autouse=True)
def clean_token_cache():
    stalker._token_cache.clear()
    yield
    stalker._token_cache.clear()


@pytest.fixture
def fake(monkeypatch):
    portal = FakePortal()
    monkeypatch.setattr(stalker, "safe_get", portal)
    return portal


def test_normalize_mac():
    assert normalize_mac("00:1a:79:aa:bb:cc") == "00:1A:79:AA:BB:CC"
    assert normalize_mac("00-1A-79-AA-BB-CC") == "00:1A:79:AA:BB:CC"
    for bad in ["", "00:1A:79:AA:BB", "00:1A:79:AA:BB:CC:DD", "zz:1A:79:AA:BB:CC", "001A79AABBCC"]:
        with pytest.raises(StalkerError):
            normalize_mac(bad)


@pytest.mark.parametrize(
    "raw,expected_root",
    [
        ("portal.test:8080", "http://portal.test:8080"),
        ("http://portal.test:8080/", "http://portal.test:8080"),
        ("http://portal.test:8080/c/", "http://portal.test:8080"),
        ("http://portal.test:8080/c/portal.php", "http://portal.test:8080"),
        ("http://portal.test:8080/server/load.php", "http://portal.test:8080"),
        ("http://portal.test/stalker_portal/c/", "http://portal.test/stalker_portal"),
    ],
)
def test_normalize_portal(raw, expected_root):
    portal = normalize_portal(raw)
    assert portal.root == expected_root
    assert portal.api_url == expected_root + "/server/load.php"
    assert portal.referer == expected_root + "/c/"


def test_load_stalker_maps_channels_and_auth(fake):
    result = load_stalker("http://portal.test:8080/c/", "00:1a:79:aa:bb:cc")
    assert result["source_id"].startswith("stalker-")
    assert result["mac"] == "00:1A:79:AA:BB:CC"
    assert result["portal"] == "http://portal.test:8080"
    assert result["count"] == 2
    assert result["warnings"] == []
    assert result["account"]["status"] == "Active"

    live, vod = result["channels"]
    assert live["id"] == "stalker-live-101"
    assert live["kind"] == "live"
    assert live["name"] == "News HD"
    assert live["group"] == "News"
    assert live["url"] == ""
    assert live["cmd"] == "http://localhost/ch/101"
    assert live["logo"] == "http://portal.test:8080/stalker_portal/misc/logo.png"
    assert vod["id"] == "stalker-vod-201"
    assert vod["kind"] == "vod"
    assert vod["group"] == "Films"
    assert vod["cmd"] == "/media/201"

    profile_calls = [c for c in fake.calls if c["params"].get("action") == "get_profile"]
    assert len(profile_calls) == 1
    assert profile_calls[0]["headers"]["Cookie"].startswith("mac=00:1A:79:AA:BB:CC")
    assert profile_calls[0]["headers"]["Authorization"] == "Bearer TOKEN123"
    assert profile_calls[0]["params"]["device_id"]
    assert profile_calls[0]["params"]["sn"]
    handshake = [c for c in fake.calls if c["params"].get("action") == "handshake"]
    assert len(handshake) == 1


def test_load_stalker_rejects_empty_profile(fake):
    fake.profile = {}
    with pytest.raises(StalkerError):
        load_stalker("http://portal.test", "00:1A:79:AA:BB:CC")


def test_load_stalker_rejects_blocked_mac(fake):
    fake.profile = {"id": "1", "blocked": "1"}
    with pytest.raises(StalkerError, match="blocked"):
        load_stalker("http://portal.test", "00:1A:79:AA:BB:CC")


def test_resolve_link_strips_ffmpeg_prefix(fake):
    url = resolve_stalker_link("http://portal.test", "00:1A:79:AA:BB:CC", "live", "http://localhost/ch/101")
    assert url == "http://cdn.test/live/101.m3u8"


def test_resolve_link_retries_once_on_failure(fake):
    fake.create_link_error_once = True
    url = resolve_stalker_link("http://portal.test", "00:1A:79:AA:BB:CC", "live", "http://localhost/ch/101")
    assert url == "http://cdn.test/live/101.m3u8"
    assert len([c for c in fake.calls if c["params"].get("action") == "handshake"]) == 2


def test_resolve_link_rejects_bad_kind(fake):
    with pytest.raises(StalkerError):
        resolve_stalker_link("http://portal.test", "00:1A:79:AA:BB:CC", "bogus", "cmd")


def test_resolve_link_rejects_empty_cmd(fake):
    with pytest.raises(StalkerError):
        resolve_stalker_link("http://portal.test", "00:1A:79:AA:BB:CC", "live", " ")
