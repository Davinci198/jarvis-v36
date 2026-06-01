"""Backend tests for JARVIS IPTV API."""
import os
import pytest
import requests

BASE_URL = os.environ.get("EXPO_PUBLIC_BACKEND_URL", "https://app-builder-6253.preview.emergentagent.com").rstrip("/")

SAMPLE_M3U = """#EXTM3U
#EXTINF:-1 tvg-id="bbc1.uk" tvg-logo="http://logo.tld/bbc.png" group-title="UK News",BBC One
http://stream.tld/bbc1.m3u8
#EXTINF:-1 group-title="Movies",The Matrix
http://stream.tld/matrix.mp4
#EXTINF:-1 group-title="TV Series",Breaking Bad S01E01
http://stream.tld/bb_s01e01.mkv
"""


# ---- Health ----
class TestHealth:
    def test_root_version(self):
        r = requests.get(f"{BASE_URL}/api/", timeout=15)
        assert r.status_code == 200, r.text
        body = r.json()
        assert body.get("version") == "V36.1"
        assert "JARVIS" in body.get("message", "")


# ---- M3U Raw Parse ----
class TestParseRaw:
    def test_parse_raw_returns_channels(self):
        r = requests.post(
            f"{BASE_URL}/api/playlist/parse-raw",
            json={"content": SAMPLE_M3U},
            timeout=20,
        )
        assert r.status_code == 200, r.text
        data = r.json()
        assert data["count"] == 3
        assert len(data["channels"]) == 3
        kinds = [c["kind"] for c in data["channels"]]
        # BBC One -> live, Matrix -> vod (group=Movies), Breaking Bad -> series (group=TV Series)
        assert kinds[0] == "live"
        assert kinds[1] == "vod"
        assert kinds[2] == "series"
        assert data["channels"][0]["name"] == "BBC One"
        assert data["channels"][0]["logo"] == "http://logo.tld/bbc.png"
        assert "source_id" in data

    def test_parse_raw_then_get(self):
        r = requests.post(
            f"{BASE_URL}/api/playlist/parse-raw",
            json={"content": SAMPLE_M3U},
            timeout=20,
        )
        sid = r.json()["source_id"]
        g = requests.get(f"{BASE_URL}/api/playlist/{sid}", timeout=15)
        assert g.status_code == 200
        assert g.json()["count"] == 3


# ---- M3U URL fetch errors ----
class TestParseUrl:
    def test_invalid_url_returns_502(self):
        r = requests.post(
            f"{BASE_URL}/api/playlist/parse",
            json={"url": "http://this-host-does-not-exist-xyz123.invalid/p.m3u"},
            timeout=45,
        )
        assert r.status_code == 502, r.text
        assert "detail" in r.json()


# ---- Xtream ----
class TestXtream:
    def test_xtream_load_bogus_502(self):
        r = requests.post(
            f"{BASE_URL}/api/xtream/load",
            json={
                "host": "http://nonexistent-xtream-host-xyz123.invalid",
                "username": "u",
                "password": "p",
            },
            timeout=45,
        )
        assert r.status_code == 502, r.text
        assert "detail" in r.json()

    def test_xtream_login_bogus_502(self):
        r = requests.post(
            f"{BASE_URL}/api/xtream/login",
            json={
                "host": "http://nonexistent-xtream-host-xyz123.invalid",
                "username": "u",
                "password": "p",
            },
            timeout=45,
        )
        assert r.status_code == 502, r.text


# ---- 404 ----
class TestNotFound:
    def test_playlist_not_found(self):
        r = requests.get(f"{BASE_URL}/api/playlist/does-not-exist-xyz", timeout=15)
        assert r.status_code == 404
