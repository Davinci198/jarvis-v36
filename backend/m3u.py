"""M3U playlist parsing with stable channel identifiers."""
from __future__ import annotations

import hashlib
import re
from typing import Any, Dict, List, Optional
from urllib.parse import urlparse

EXTINF_PREFIX = "#EXTINF:"
ATTR_RE = re.compile(r'([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"')
SERIES_RE = re.compile(r"\b(?:series|serial|tv[ -]?shows?|shows?)\b", re.IGNORECASE)
VOD_RE = re.compile(r"\b(?:vod|movies?|films?|cinema)\b", re.IGNORECASE)
VOD_EXTENSIONS = (".mp4", ".mkv", ".avi", ".mov", ".webm", ".m4v")
DURATION_RE = re.compile(r"^\s*-?\d+(?:\.\d+)?\b")


def _split_extinf(line: str) -> tuple[str, str]:
    """Split '#EXTINF:<attrs>,<name>' at the first comma outside quotes."""
    body = line[len(EXTINF_PREFIX):]
    in_quotes = False
    for index, char in enumerate(body):
        if char == '"':
            in_quotes = not in_quotes
        elif char == "," and not in_quotes:
            left = DURATION_RE.sub("", body[:index])
            return left, body[index + 1:].strip()
    return DURATION_RE.sub("", body), ""


def detect_kind(group: str, url: str) -> str:
    """Classify a channel as live / vod / series using whole words and URL path."""
    group_text = (group or "").lower()
    if SERIES_RE.search(group_text):
        return "series"
    if VOD_RE.search(group_text):
        return "vod"
    path = urlparse(url or "").path.lower()
    if path.endswith(VOD_EXTENSIONS):
        return "vod"
    return "live"


def _stable_id(tvg_id: Optional[str], name: str, url: str, seen: Dict[str, int]) -> str:
    digest = hashlib.sha1(f"{tvg_id or ''}|{name}|{url}".encode("utf-8")).hexdigest()[:16]
    count = seen.get(digest, 0)
    seen[digest] = count + 1
    return digest if count == 0 else f"{digest}-{count}"


def parse_m3u(content: str) -> List[Dict[str, Any]]:
    """Parse an M3U playlist into JARVIS channel dicts.

    IDs are derived from (tvg-id, name, url) so favorites survive a re-parse
    of the same playlist.
    """
    channels: List[Dict[str, Any]] = []
    current: Optional[Dict[str, Any]] = None
    pending_group: Optional[str] = None
    seen: Dict[str, int] = {}

    for raw in (content or "").splitlines():
        line = raw.strip().lstrip("\ufeff")
        if not line:
            continue
        upper = line.upper()
        if upper.startswith(EXTINF_PREFIX):
            attrs_text, name = _split_extinf(line)
            attrs = dict(ATTR_RE.findall(attrs_text))
            current = {
                "name": name or attrs.get("tvg-name") or "Unknown",
                "logo": attrs.get("tvg-logo") or attrs.get("logo"),
                "group": attrs.get("group-title") or pending_group,
                "tvg_id": attrs.get("tvg-id"),
                "url": "",
            }
            pending_group = None
        elif upper.startswith("#EXTGRP:"):
            group = line.split(":", 1)[1].strip() or None
            if current is not None and not current.get("group"):
                current["group"] = group
            else:
                pending_group = group
        elif line.startswith("#"):
            if upper.startswith("#EXTINF"):
                # Malformed EXTINF line: drop the pending entry.
                current = None
            continue
        else:
            if current is None:
                continue
            url = line
            group = current.get("group") or pending_group
            current["url"] = url
            current["group"] = group
            current["kind"] = detect_kind(group or "", url)
            current["id"] = _stable_id(current.get("tvg_id"), current.get("name") or "", url, seen)
            channels.append(current)
            current = None
            pending_group = None

    return channels
