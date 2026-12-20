"""API tests for JARVIS IPTV backend (self-contained, no network/Mongo)."""
import pytest

import server as jarvis_server
from security import FetchError


SAMPLE_M3U = """#EXTM3U
#EXTINF:-1 tvg-id="bbc1.uk" tvg-logo="http://logo.tld/bbc.png" group-title="UK News",BBC One
http://stream.tld/bbc1.m3u8
#EXTINF:-1 group-title="Movies",The Matrix
http://stream.tld/matrix.mp4
#EXTINF:-1 group-title="TV Series",Breaking Bad S01E01
http://stream.tld/bb_s01e01.mkv
"""


class FakeHTTPResponse:
    def __init__(self, text="", status_code=200, encoding="utf-8"):
        self.content = text.encode(encoding)
        self.encoding = encoding
        self.status_code = status_code
        self.headers = {}

    def json(self):
        import json
        return json.loads(self.content)


def test_health_root(client):
    r = client.get("/api/")
    assert r.status_code == 200
    body = r.json()
    assert body["version"] == "V36.2"
    assert "JARVIS" in body["message"]


# ---- M3U raw ----

def test_parse_raw_returns_channels_with_stable_ids(client):
    r = client.post("/api/playlist/parse-raw", json={"content": SAMPLE_M3U})
    assert r.status_code == 200
    data = r.json()
    assert data["count"] == 3
    assert [c["kind"] for c in data["channels"]] == ["live", "vod", "series"]
    assert data["channels"][0]["name"] == "BBC One"
    assert data["channels"][0]["logo"] == "http://logo.tld/bbc.png"
    ids = [c["id"] for c in data["channels"]]
    again = client.post("/api/playlist/parse-raw", json={"content": SAMPLE_M3U}).json()
    assert [c["id"] for c in again["channels"]] == ids


def test_parse_raw_caches_and_deletes(client):
    sid = client.post("/api/playlist/parse-raw", json={"content": SAMPLE_M3U}).json()["source_id"]
    g = client.get(f"/api/playlist/{sid}")
    assert g.status_code == 200
    assert g.json()["count"] == 3
    d = client.delete(f"/api/playlist/{sid}")
    assert d.status_code == 200
    assert d.json()["deleted"] == 1
    assert client.get(f"/api/playlist/{sid}").status_code == 404


def test_parse_raw_rejects_oversize(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "MAX_M3U_BYTES", 32)
    r = client.post("/api/playlist/parse-raw", json={"content": "x" * 200})
    assert r.status_code == 413


def test_playlist_not_found(client):
    assert client.get("/api/playlist/does-not-exist-xyz").status_code == 404


# ---- M3U URL ----

def test_parse_url_blocks_private_targets(client):
    for url in ["http://127.0.0.1/p.m3u", "http://192.168.1.1/p.m3u", "file:///etc/passwd", "http://169.254.169.254/latest"]:
        r = client.post("/api/playlist/parse", json={"url": url})
        assert r.status_code in (400, 422), (url, r.status_code, r.text)


def test_parse_url_fetch_error_returns_502(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "safe_get", lambda *a, **k: (_ for _ in ()).throw(FetchError("boom")))
    r = client.post("/api/playlist/parse", json={"url": "https://93.184.216.34/p.m3u"})
    assert r.status_code == 502
    assert "Failed to fetch playlist" in r.json()["detail"]


def test_parse_url_success(client, monkeypatch):
    sample = SAMPLE_M3U.encode("latin-1")
    resp = FakeHTTPResponse()
    resp.content = sample
    monkeypatch.setattr(jarvis_server, "safe_get", lambda *a, **k: resp)
    r = client.post("/api/playlist/parse", json={"url": "https://93.184.216.34/pl.m3u"})
    assert r.status_code == 200
    assert r.json()["count"] == 3


def test_parse_url_with_mac_sends_mag_headers(client, monkeypatch):
    captured = {}
    resp = FakeHTTPResponse()
    resp.content = SAMPLE_M3U.encode("latin-1")

    def fake_get(url, **kwargs):
        captured.update(kwargs)
        return resp

    monkeypatch.setattr(jarvis_server, "safe_get", fake_get)
    r = client.post(
        "/api/playlist/parse",
        json={"url": "https://93.184.216.34/get.php?type=m3u_plus", "mac": "00:1a:79:c0:7a:34"},
    )
    assert r.status_code == 200
    headers = captured["headers"]
    assert "Mag200" in headers["User-Agent"]
    assert "mac=00:1A:79:C0:7A:34" in headers["Cookie"]


def test_parse_url_rejects_invalid_mac(client):
    r = client.post(
        "/api/playlist/parse",
        json={"url": "https://93.184.216.34/pl.m3u", "mac": "bad-mac"},
    )
    assert r.status_code == 400
    assert "MAC" in r.json()["detail"]


# ---- Xtream ----

def test_xtream_login_rejects_bad_credentials(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "_xtream_get", lambda *a, **k: {"user_info": {"auth": 0}})
    r = client.post("/api/xtream/login", json={"host": "http://xtream.test", "username": "u", "password": "p"})
    assert r.status_code == 401


def test_xtream_login_accepts_valid_credentials(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "_xtream_get", lambda *a, **k: {"user_info": {"auth": 1, "status": "Active"}})
    r = client.post("/api/xtream/login", json={"host": "http://xtream.test", "username": "u", "password": "p"})
    assert r.status_code == 200
    assert r.json()["user_info"]["auth"] == 1


def test_xtream_load_requires_valid_credentials(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "_xtream_get", lambda *a, **k: {"user_info": {"auth": 0}})
    r = client.post("/api/xtream/load", json={"host": "http://xtream.test", "username": "u", "password": "p"})
    assert r.status_code == 401


def test_xtream_load_normalizes_channels(client, monkeypatch):
    def fake_get(host, params, timeout=20):
        action = params.get("action")
        if action is None:
            return {"user_info": {"auth": 1}}
        return {
            "get_live_categories": [{"category_id": "1", "category_name": "News"}],
            "get_vod_categories": [{"category_id": "2", "category_name": "Movies"}],
            "get_series_categories": [{"category_id": "3", "category_name": "Shows"}],
            "get_live_streams": [{"stream_id": 10, "name": "Live One", "category_id": "1", "stream_icon": "http://i/1.png", "epg_channel_id": "x"}],
            "get_vod_streams": [{"stream_id": 20, "name": "Movie One", "category_id": "2", "container_extension": "mkv"}],
            "get_series": [{"series_id": 30, "name": "Show One", "category_id": "3", "cover": "http://i/3.jpg"}],
        }.get(action, [])

    monkeypatch.setattr(jarvis_server, "_xtream_get", fake_get)
    r = client.post("/api/xtream/load", json={"host": "xtream.test:8080", "username": "u ser", "password": "p@ss"})
    assert r.status_code == 200
    data = r.json()
    assert data["count"] == 3
    live, vod, series = data["channels"]
    assert live["kind"] == "live" and live["group"] == "News"
    assert live["url"] == "http://xtream.test:8080/live/u%20ser/p%40ss/10.m3u8"
    assert vod["kind"] == "vod"
    assert vod["url"].endswith("/movie/u%20ser/p%40ss/20.mkv")
    assert series["kind"] == "series" and series["url"] == ""
    # Credentials are not persisted server-side.
    assert jarvis_server.db.playlists.docs == {}


def test_xtream_blocks_private_host(client):
    r = client.post("/api/xtream/load", json={"host": "http://169.254.169.254", "username": "u", "password": "p"})
    assert r.status_code == 400


# ---- Stalker ----

def test_stalker_load_validates_mac(client):
    r = client.post("/api/stalker/load", json={"portal": "http://portal.test", "mac": "zz:zz:zz:zz:zz:zz"})
    assert r.status_code == 502
    assert "MAC" in r.json()["detail"]
    short = client.post("/api/stalker/load", json={"portal": "http://portal.test", "mac": "bad"})
    assert short.status_code == 422


def test_stalker_load_endpoint(client, monkeypatch):
    monkeypatch.setattr(
        jarvis_server,
        "load_stalker",
        lambda portal, mac: {
            "source_id": "stalker-abc",
            "portal": portal,
            "mac": mac,
            "count": 1,
            "channels": [{"id": "stalker-live-1", "name": "One", "url": "", "kind": "live", "cmd": "/ch/1"}],
            "account": {},
            "warnings": [],
        },
    )
    r = client.post("/api/stalker/load", json={"portal": "http://portal.test", "mac": "00:1A:79:AA:BB:CC"})
    assert r.status_code == 200
    assert r.json()["channels"][0]["cmd"] == "/ch/1"


def test_stalker_link_endpoint(client, monkeypatch):
    monkeypatch.setattr(
        jarvis_server,
        "resolve_stalker_link",
        lambda portal, mac, kind, cmd: "http://cdn.test/live.m3u8",
    )
    r = client.post(
        "/api/stalker/link",
        json={"portal": "http://portal.test", "mac": "00:1A:79:AA:BB:CC", "kind": "live", "cmd": "/ch/1"},
    )
    assert r.status_code == 200
    assert r.json()["url"] == "http://cdn.test/live.m3u8"


def test_stalker_link_rejects_bad_kind(client, monkeypatch):
    from stalker import resolve_stalker_link

    monkeypatch.setattr(jarvis_server, "resolve_stalker_link", resolve_stalker_link)
    r = client.post(
        "/api/stalker/link",
        json={"portal": "http://portal.test", "mac": "00:1A:79:AA:BB:CC", "kind": "bogus", "cmd": "/ch/1"},
    )
    assert r.status_code == 502


# ---- API key ----

def test_api_key_middleware(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "API_KEY", "secret-key")
    monkeypatch.setattr(jarvis_server, "ALLOW_INSECURE_LOCAL_DEV", False)
    assert client.get("/api/").status_code == 200
    assert client.post("/api/playlist/parse-raw", json={"content": "#EXTM3U\n"}).status_code == 401
    ok = client.post(
        "/api/playlist/parse-raw",
        json={"content": "#EXTM3U\n"},
        headers={"X-API-Key": "secret-key"},
    )
    assert ok.status_code == 200


def test_missing_api_key_denies_protected_endpoints_by_default(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "API_KEY", "")
    monkeypatch.setattr(jarvis_server, "ALLOW_INSECURE_LOCAL_DEV", False)
    assert client.get("/api/").status_code == 200
    for response in [
        client.post("/api/playlist/parse-raw", json={"content": "#EXTM3U\n"}),
        client.get("/api/playlist/any"),
        client.delete("/api/playlist/any"),
    ]:
        assert response.status_code == 503


def test_missing_api_key_allows_explicit_local_dev(client, monkeypatch):
    monkeypatch.setattr(jarvis_server, "API_KEY", "")
    monkeypatch.setattr(jarvis_server, "ALLOW_INSECURE_LOCAL_DEV", True)
    assert client.get("/api/").status_code == 200
    assert client.post("/api/playlist/parse-raw", json={"content": "#EXTM3U\n"}).status_code == 200
