"""Minimal MAG/Stalker Portal client (MAC-address based authentication).

Implements the subset needed by an IPTV player: handshake, profile, live/VOD/
series listing and create_link (stream URL resolution). Works with standard
portal.php / server/load.php MAG portals.
"""
from __future__ import annotations

import hashlib
import json
import re
import threading
import time
from dataclasses import dataclass
from typing import Any, Dict, List, Optional, Tuple
from urllib.parse import unquote, urlencode, urlparse, urlunparse

try:  # package import (pytest backend.tests)
    from .security import FetchError, UnsafeURLError, response_text, safe_get, validate_public_url
except ImportError:  # module import (cd backend && uvicorn server:app)
    from security import FetchError, UnsafeURLError, response_text, safe_get, validate_public_url

MAC_RE = re.compile(r"^[0-9A-Fa-f]{2}([:\-][0-9A-Fa-f]{2}){5}$")
URL_MAC_RE = re.compile(r"(?:^|[?&])mac=([0-9A-Fa-f]{2}(?::[0-9A-Fa-f]{2}){5})", re.IGNORECASE)
STALKER_UA = (
    "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 "
    "(KHTML, like Gecko) Mag200 stbapp ver: 2 rev: 250 Safari/533.3"
)
STALKER_TIMEOUT = 20
STALKER_MAX_BYTES = 20 * 1024 * 1024
TOKEN_TTL_SECONDS = 600
MAX_PAGES = 50
STB_VER = (
    "ImageDescription: 0.2.18-r23-250; ImageDate: Fri Aug 31 10:56:56 EEST 2018; "
    "PORTAL version: 5.6.1; API Version: JS API version: 343; "
    "STB API version: 146; Player Engine version: 0x58c"
)


class StalkerError(RuntimeError):
    """The portal refused, errored or returned something unusable."""


@dataclass(frozen=True)
class Portal:
    root: str
    api_url: str
    referer: str
    host: str


def normalize_mac(mac: str) -> str:
    if not isinstance(mac, str) or not MAC_RE.match(mac.strip()):
        raise StalkerError("Invalid MAC address (expected AA:BB:CC:DD:EE:FF)")
    return mac.strip().replace("-", ":").upper()


def normalize_portal(raw: str) -> Portal:
    if not isinstance(raw, str) or not raw.strip():
        raise UnsafeURLError("Portal URL is empty")
    value = raw.strip()
    if len(value) > 2048:
        raise UnsafeURLError("Portal URL is too long")
    if "://" not in value:
        value = "http://" + value
    value = value.rstrip("/")
    parsed = urlparse(value)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise UnsafeURLError("Invalid portal URL")
    path = parsed.path.rstrip("/")
    lower_path = path.lower()
    if lower_path.endswith("/portal.php"):
        path = path[:-len("/portal.php")]
    if lower_path.endswith("/server/load.php"):
        path = path[:-len("/server/load.php")]
    if path.endswith("/c"):
        path = path[:-2]
    root = urlunparse((parsed.scheme, parsed.netloc, path, "", "", "")).rstrip("/")
    api_url = validate_public_url(root + "/server/load.php")
    return Portal(root=root, api_url=api_url, referer=root + "/c/", host=parsed.hostname or "")


def _device_ids(mac: str) -> Tuple[str, str, str]:
    sn = hashlib.md5(mac.encode("utf-8")).hexdigest().upper()[:13]
    device_id = hashlib.sha256(mac.encode("utf-8")).hexdigest().upper()
    device_id2 = hashlib.sha256((mac + sn).encode("utf-8")).hexdigest().upper()
    return sn, device_id, device_id2


def mag_request_headers(url: str, mac: Optional[str] = None) -> Dict[str, str]:
    """Build MAG/Stalker headers for playlist URLs gated by a MAC address.

    Accepts an explicit MAC or auto-detects one from the URL query (including
    copy-pasted URLs where `?mac=...` is embedded after another `?`). Returns
    an empty dict when no valid MAC is present so ordinary M3U URLs stay
    untouched.
    """
    resolved: Optional[str] = None
    if mac:
        resolved = normalize_mac(mac)
    else:
        match = URL_MAC_RE.search(unquote(url))
        if match:
            resolved = match.group(1).replace("-", ":").upper()
    if not resolved:
        return {}
    parsed = urlparse(url)
    origin = f"{parsed.scheme}://{parsed.netloc}"
    return {
        "User-Agent": STALKER_UA,
        "Referer": origin + "/c/",
        "X-User-Agent": "Model: MAG250; Link: WiFi",
        "Cookie": f"mac={resolved}; stb_lang=en; timezone=Europe/Bucharest",
    }


def _headers(portal: Portal, mac: str, token: Optional[str]) -> Dict[str, str]:
    headers = {
        "User-Agent": STALKER_UA,
        "Referer": portal.referer,
        "Accept": "*/*",
        "X-User-Agent": "Model: MAG250; Link: WiFi",
        "Cookie": f"mac={mac}; stb_lang=en; timezone=Europe/Bucharest",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return headers


def _call(portal: Portal, mac: str, token: Optional[str], params: Dict[str, str]) -> Any:
    query = {"JsHttpRequest": "1-xml", **params}
    url = portal.api_url + "?" + urlencode(query)
    try:
        response = safe_get(
            url,
            headers=_headers(portal, mac, token),
            timeout=STALKER_TIMEOUT,
            max_bytes=STALKER_MAX_BYTES,
        )
    except FetchError as exc:
        raise StalkerError(f"Portal request failed: {exc}") from exc
    body = response_text(response).strip()
    if not body:
        raise StalkerError("Portal returned an empty response")
    try:
        payload = json.loads(body)
    except ValueError as exc:
        raise StalkerError("Portal returned a non-JSON response") from exc
    if isinstance(payload, dict) and "js" in payload:
        return payload["js"]
    return payload


def handshake(portal: Portal, mac: str) -> str:
    payload = _call(portal, mac, None, {"type": "stb", "action": "handshake", "token": "", "prehash": "0"})
    token = payload.get("token") if isinstance(payload, dict) else None
    if not token:
        raise StalkerError("Portal did not return an auth token (is this a Stalker/MAG portal?)")
    return str(token)


def get_profile(portal: Portal, mac: str, token: str) -> Dict[str, Any]:
    sn, device_id, device_id2 = _device_ids(mac)
    params = {
        "type": "stb",
        "action": "get_profile",
        "hd": "1",
        "ver": STB_VER,
        "num_banks": "2",
        "sn": sn,
        "stb_type": "MAG250",
        "client_type": "STB",
        "image_version": "218",
        "video_out": "hdmi",
        "device_id": device_id,
        "device_id2": device_id2,
        "signature": "",
        "auth_second_step": "1",
        "hw_version": "1.7-BD-00",
        "not_valid_token": "0",
    }
    profile = _call(portal, mac, token, params)
    if not isinstance(profile, dict) or not profile:
        raise StalkerError("Portal rejected the MAC address or returned an empty profile")
    if str(profile.get("blocked", "0")) == "1":
        raise StalkerError("This MAC address is blocked on the portal")
    identity = profile.get("id") or profile.get("mac") or profile.get("status") or profile.get("expire")
    if not identity:
        raise StalkerError("Portal rejected the MAC address (empty profile identity)")
    return profile


_token_lock = threading.Lock()
_token_cache: Dict[Tuple[str, str], Tuple[str, float]] = {}


def get_token(portal: Portal, mac: str, force: bool = False) -> str:
    key = (portal.api_url, mac)
    now = time.time()
    with _token_lock:
        cached = _token_cache.get(key)
        if cached and not force and now - cached[1] < TOKEN_TTL_SECONDS:
            return cached[0]
    token = handshake(portal, mac)
    with _token_lock:
        _token_cache[key] = (token, time.time())
    return token


def _as_int(value: Any, default: int = -1) -> int:
    try:
        return int(value)
    except (TypeError, ValueError):
        return default


def _extract_items(payload: Any) -> Tuple[List[Dict[str, Any]], Optional[Dict[str, Any]]]:
    if isinstance(payload, list):
        return [item for item in payload if isinstance(item, dict)], None
    if isinstance(payload, dict):
        for key in ("data", "results", "channels", "items"):
            value = payload.get(key)
            if isinstance(value, list):
                return [item for item in value if isinstance(item, dict)], payload
            if isinstance(value, dict):
                nested, meta = _extract_items(value)
                if nested:
                    return nested, meta or payload
        return [], payload
    return [], None


def _categories(portal: Portal, mac: str, token: str, stype: str, action: str) -> Dict[str, str]:
    payload = _call(portal, mac, token, {"type": stype, "action": action})
    items, _ = _extract_items(payload)
    if not items and isinstance(payload, dict):
        items = [value for value in payload.values() if isinstance(value, dict) and "title" in value]
    result: Dict[str, str] = {}
    for item in items:
        if item.get("id") is not None:
            result[str(item["id"])] = str(item.get("title") or item.get("name") or "")
    return result


def _paged_list(
    portal: Portal, mac: str, token: str, stype: str, action: str, extra: Optional[Dict[str, str]] = None
) -> List[Dict[str, Any]]:
    collected: List[Dict[str, Any]] = []
    page = 1
    while page <= MAX_PAGES:
        params = {
            "type": stype,
            "action": action,
            "category": "*",
            "p": str(page),
            "sortby": "added",
            "fav": "0",
        }
        if extra:
            params.update(extra)
        payload = _call(portal, mac, token, params)
        items, meta = _extract_items(payload)
        if not items:
            break
        collected.extend(items)
        total = _as_int(meta.get("total_items"), -1) if isinstance(meta, dict) else -1
        per_page = _as_int(meta.get("max_page_items"), -1) if isinstance(meta, dict) else -1
        if total > 0 and len(collected) >= total:
            break
        if per_page > 0 and len(items) < per_page:
            break
        if total <= 0:
            # No pagination metadata: this is all the portal gives us.
            break
        page += 1
    return collected


def _live_items(portal: Portal, mac: str, token: str) -> List[Dict[str, Any]]:
    payload = _call(portal, mac, token, {"type": "itv", "action": "get_all_channels"})
    items, meta = _extract_items(payload)
    total = _as_int(meta.get("total_items"), -1) if isinstance(meta, dict) else -1
    if not items or (total > 0 and total > len(items)):
        items = _paged_list(portal, mac, token, "itv", "get_ordered_list")
    return items


def _map_item(
    portal: Portal,
    item: Dict[str, Any],
    kind: str,
    genres: Dict[str, str],
    seen: Dict[str, int],
) -> Optional[Dict[str, Any]]:
    raw_id = item.get("id")
    if raw_id is None:
        raw_id = item.get("series_id") if kind == "series" else item.get("stream_id")
    if raw_id is None:
        raw_id = item.get("cmd") or item.get("name")
    if raw_id is None:
        return None
    base_id = f"stalker-{kind}-{raw_id}"
    count = seen.get(base_id, 0)
    seen[base_id] = count + 1
    channel_id = base_id if count == 0 else f"{base_id}-{count}"
    name = str(item.get("name") or item.get("title") or item.get("o_name") or "Unknown")
    genre_key = str(item.get("tv_genre_id") or item.get("category_id") or item.get("genre_id") or "")
    logo = item.get("logo") or item.get("screenshot_uri") or item.get("cover") or item.get("tv_icon")
    logo_str: Optional[str] = None
    if logo:
        logo_str = str(logo)
        if logo_str.startswith("/"):
            logo_str = portal.root + logo_str
        elif not logo_str.startswith(("http://", "https://")):
            logo_str = portal.root + "/" + logo_str
    channel: Dict[str, Any] = {
        "id": channel_id,
        "name": name,
        "url": "",
        "logo": logo_str,
        "group": genres.get(genre_key),
        "tvg_id": item.get("xmltv_id") or item.get("epg_channel_id"),
        "kind": kind,
        "stalker": True,
    }
    cmd = item.get("cmd") if kind != "series" else None
    if cmd:
        channel["cmd"] = str(cmd)
    return channel


def load_stalker(portal_raw: str, mac_raw: str) -> Dict[str, Any]:
    """Handshake, authenticate the MAC and load live/VOD/series channels."""
    mac = normalize_mac(mac_raw)
    portal = normalize_portal(portal_raw)
    token = get_token(portal, mac, force=True)
    profile = get_profile(portal, mac, token)

    account: Dict[str, Any] = {}
    try:
        account_info = _call(portal, mac, token, {"type": "account_info", "action": "get_main_info"})
        if isinstance(account_info, dict):
            for key in ("status", "expire", "tariff_plan", "phone", "ls"):
                if key in account_info:
                    account[key] = account_info.get(key)
    except StalkerError:
        pass
    if not account:
        for key in ("status", "expire", "tariff_plan", "phone", "ls"):
            if key in profile:
                account[key] = profile.get(key)

    warnings: List[str] = []
    channels: List[Dict[str, Any]] = []
    seen: Dict[str, int] = {}

    live_genres: Dict[str, str] = {}
    try:
        live_genres = _categories(portal, mac, token, "itv", "get_genres")
        for item in _live_items(portal, mac, token):
            channel = _map_item(portal, item, "live", live_genres, seen)
            if channel:
                channels.append(channel)
    except StalkerError as exc:
        warnings.append(f"live: {exc}")

    try:
        vod_genres = _categories(portal, mac, token, "vod", "get_categories")
        for item in _paged_list(portal, mac, token, "vod", "get_ordered_list"):
            channel = _map_item(portal, item, "vod", vod_genres, seen)
            if channel:
                channels.append(channel)
    except StalkerError as exc:
        warnings.append(f"vod: {exc}")

    try:
        series_genres = _categories(portal, mac, token, "series", "get_categories")
        for item in _paged_list(portal, mac, token, "series", "get_ordered_list"):
            channel = _map_item(portal, item, "series", series_genres, seen)
            if channel:
                channels.append(channel)
    except StalkerError as exc:
        warnings.append(f"series: {exc}")

    source_id = "stalker-" + hashlib.sha1(f"{portal.root}|{mac}".encode("utf-8")).hexdigest()[:16]
    return {
        "source_id": source_id,
        "portal": portal.root,
        "mac": mac,
        "count": len(channels),
        "channels": channels,
        "account": account,
        "warnings": warnings,
    }


_LINK_PREFIX_RE = re.compile(r"^(?:ffmpeg|ffrt\d*|ffmpegv\d*|auto)\s+", re.IGNORECASE)


def resolve_stalker_link(portal_raw: str, mac_raw: str, kind: str, cmd: str) -> str:
    """Resolve a Stalker channel command to a directly playable URL."""
    mac = normalize_mac(mac_raw)
    portal = normalize_portal(portal_raw)
    if kind not in ("live", "vod", "series"):
        raise StalkerError("Invalid channel kind")
    if not isinstance(cmd, str) or not cmd.strip() or len(cmd) > 4096:
        raise StalkerError("Invalid channel command")
    stype = {"live": "itv", "vod": "vod", "series": "series"}[kind]
    last_error: Optional[Exception] = None
    for attempt in range(2):
        try:
            token = get_token(portal, mac, force=(attempt == 1))
            payload = _call(
                portal,
                mac,
                token,
                {
                    "type": stype,
                    "action": "create_link",
                    "cmd": cmd.strip(),
                    "series": "",
                    "forced_storage": "",
                    "disable_ad": "0",
                    "download": "0",
                    "force_ch_link_check": "0",
                },
            )
        except StalkerError as exc:
            last_error = exc
            continue
        link: Any = None
        if isinstance(payload, dict):
            link = payload.get("cmd") or payload.get("url") or payload.get("link")
        elif isinstance(payload, str):
            link = payload
        if not link:
            last_error = StalkerError("Portal did not return a playable link")
            continue
        link_str = _LINK_PREFIX_RE.sub("", str(link).strip()).strip()
        if not link_str.startswith(("http://", "https://")):
            raise StalkerError("Portal returned a link with an unsupported scheme")
        return link_str
    raise last_error or StalkerError("Could not resolve the stream link")
