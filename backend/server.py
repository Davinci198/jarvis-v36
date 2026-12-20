"""JARVIS IPTV backend — M3U + Xtream + Stalker (MAC) API."""
from __future__ import annotations

import asyncio
import hmac
import logging
import os
import uuid
from contextlib import asynccontextmanager
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional
from urllib.parse import quote

from dotenv import load_dotenv
from fastapi import APIRouter, FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from motor.motor_asyncio import AsyncIOMotorClient
from pydantic import BaseModel, Field

try:  # package import
    from .m3u import parse_m3u
    from .security import (
        MAX_PLAYLIST_BYTES,
        FetchError,
        UnsafeURLError,
        response_text,
        safe_get,
        validate_public_url,
    )
    from .stalker import (
        StalkerError,
        load_stalker,
        mag_request_headers,
        normalize_mac,
        resolve_stalker_link,
    )
except ImportError:  # cd backend && uvicorn server:app
    from m3u import parse_m3u
    from security import (
        MAX_PLAYLIST_BYTES,
        FetchError,
        UnsafeURLError,
        response_text,
        safe_get,
        validate_public_url,
    )
    from stalker import (
        StalkerError,
        load_stalker,
        mag_request_headers,
        normalize_mac,
        resolve_stalker_link,
    )

ROOT_DIR = Path(__file__).parent
load_dotenv(ROOT_DIR / ".env")

logging.basicConfig(level=logging.INFO, format="%(asctime)s - %(name)s - %(levelname)s - %(message)s")
logger = logging.getLogger("jarvis")

MONGO_URL = os.environ.get("MONGO_URL", "mongodb://localhost:27017")
DB_NAME = os.environ.get("DB_NAME", "jarvis_iptv")
API_KEY = os.environ.get("API_KEY", "")
ALLOW_INSECURE_LOCAL_DEV = os.environ.get("ALLOW_INSECURE_LOCAL_DEV", "").strip() == "1"
CACHE_TTL_DAYS = int(os.environ.get("PLAYLIST_CACHE_DAYS", "7"))
# Deny cross-origin browser requests by default; set ALLOWED_ORIGINS to an
# explicit comma-separated allowlist if a browser frontend needs the API.
_ORIGINS_RAW = os.environ.get("ALLOWED_ORIGINS", "").strip()
ALLOWED_ORIGINS = [
    origin.strip() for origin in _ORIGINS_RAW.split(",") if origin.strip() and origin.strip() != "*"
]

MAX_URL_LENGTH = 4096
MAX_M3U_BYTES = MAX_PLAYLIST_BYTES
MAX_REQUEST_BYTES = 12 * 1024 * 1024
MAX_FIELD_LENGTH = 512

client = AsyncIOMotorClient(MONGO_URL, serverSelectionTimeoutMS=3000)
db = client[DB_NAME]


@asynccontextmanager
async def lifespan(_: FastAPI):
    try:
        await db.playlists.create_index("expires_at", expireAfterSeconds=0)
    except Exception as exc:  # pragma: no cover - Mongo may be absent in dev/tests
        logger.warning("Could not create TTL index on playlists: %s", exc)
    yield
    client.close()


app = FastAPI(title="JARVIS IPTV API", version="36.2", lifespan=lifespan)
api_router = APIRouter(prefix="/api")


# ============== MODELS ==============

class M3UParseRequest(BaseModel):
    url: str = Field(min_length=4, max_length=MAX_URL_LENGTH)
    mac: Optional[str] = Field(default=None, max_length=32)
    source_id: Optional[str] = Field(default=None, max_length=128)


class M3URawRequest(BaseModel):
    content: str
    source_id: Optional[str] = Field(default=None, max_length=128)


class XtreamCredentials(BaseModel):
    host: str = Field(min_length=1, max_length=MAX_URL_LENGTH)
    username: str = Field(min_length=1, max_length=MAX_FIELD_LENGTH)
    password: str = Field(min_length=1, max_length=MAX_FIELD_LENGTH)


class StalkerPortalRequest(BaseModel):
    portal: str = Field(min_length=4, max_length=MAX_URL_LENGTH)
    mac: str = Field(min_length=11, max_length=32)


class StalkerLinkRequest(StalkerPortalRequest):
    cmd: str = Field(min_length=1, max_length=4096)
    kind: str = "live"


# ============== HELPERS ==============

def _now() -> datetime:
    return datetime.now(timezone.utc)


def _expiry() -> datetime:
    return _now() + timedelta(days=CACHE_TTL_DAYS)


def _normalize_host(host: str) -> str:
    value = host.strip().rstrip("/")
    if "://" not in value:
        value = "http://" + value
    return validate_public_url(value).rstrip("/")


def _xtream_url(host: str, path: str = "player_api.php", params: Optional[Dict[str, Any]] = None) -> str:
    url = f"{host}/{path.lstrip('/')}" if path else host
    if params:
        url += "?" + "&".join(f"{quote(str(k), safe='')}={quote(str(v), safe='')}" for k, v in params.items())
    return url


def _xtream_get(host: str, params: Dict[str, Any], timeout: float = 20) -> Any:
    url = _xtream_url(host, "player_api.php", params)
    response = safe_get(url, timeout=timeout, max_bytes=MAX_M3U_BYTES)
    try:
        return response.json()
    except ValueError as exc:
        raise FetchError("Xtream server returned invalid JSON") from exc


def _xtream_authenticate(host: str, username: str, password: str) -> Dict[str, Any]:
    try:
        info = _xtream_get(host, {"username": username, "password": password})
    except FetchError as exc:
        raise HTTPException(status_code=502, detail=f"Xtream login failed: {exc}") from exc
    user_info = info.get("user_info") if isinstance(info, dict) else None
    if not isinstance(user_info, dict) or not user_info.get("auth"):
        raise HTTPException(status_code=401, detail="Invalid Xtream credentials")
    return info


@app.middleware("http")
async def api_key_middleware(request: Request, call_next):
    path = request.url.path
    if request.method in ("POST", "PUT", "PATCH"):
        content_length = request.headers.get("content-length", "")
        if content_length.isdigit() and int(content_length) > MAX_REQUEST_BYTES:
            return JSONResponse(status_code=413, content={"detail": "Request body is too large"})
    if path.startswith("/api") and path != "/api/":
        if not API_KEY:
            if not ALLOW_INSECURE_LOCAL_DEV:
                return JSONResponse(
                    status_code=503,
                    content={"detail": "API key not configured. Set API_KEY or ALLOW_INSECURE_LOCAL_DEV=1 for local dev."},
                )
        else:
            supplied = request.headers.get("x-api-key", "")
            if not hmac.compare_digest(supplied, API_KEY):
                return JSONResponse(status_code=401, content={"detail": "Invalid or missing API key"})
    return await call_next(request)


# ============== ROUTES ==============

@api_router.get("/")
async def root():
    return {"message": "JARVIS CENTER API ONLINE", "version": "V36.2"}


@api_router.post("/playlist/parse")
async def parse_playlist_from_url(req: M3UParseRequest):
    try:
        url = validate_public_url(req.url)
        mac = normalize_mac(req.mac) if req.mac else None

        def fetch() -> str:
            # M3U-with-MAC links (URL or optional MAC field) need MAG headers.
            headers = mag_request_headers(url, mac)
            response = safe_get(
                url,
                headers=headers or None,
                timeout=30,
                max_bytes=MAX_M3U_BYTES,
            )
            return response_text(response)

        try:
            content = await asyncio.to_thread(fetch)
        except FetchError as exc:
            detail = f"Failed to fetch playlist: {exc}"
            low_url = url.lower()
            if "get.php" in low_url and any(code in str(exc) for code in ("454", "512")):
                detail += (
                    " — linkul get.php nu acceptă acest MAC/user; pentru liste cu MAC "
                    "folosește modul STALKER MAC (portal + MAC)."
                )
            raise HTTPException(status_code=502, detail=detail) from exc
        channels = parse_m3u(content)
        source_id = req.source_id or str(uuid.uuid4())
        doc = {
            "source_id": source_id,
            "url": url,
            "kind": "m3u_url",
            "count": len(channels),
            "channels": channels,
            "updated_at": _now(),
            "expires_at": _expiry(),
        }
        await db.playlists.replace_one({"source_id": source_id}, doc, upsert=True)
        return {"source_id": source_id, "count": len(channels), "channels": channels}
    except HTTPException:
        raise
    except (UnsafeURLError, StalkerError) as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("Parse error")
        raise HTTPException(status_code=500, detail="Failed to parse playlist") from exc


@api_router.post("/playlist/parse-raw")
async def parse_playlist_raw(req: M3URawRequest):
    try:
        if len(req.content.encode("utf-8", errors="ignore")) > MAX_M3U_BYTES:
            raise HTTPException(status_code=413, detail="M3U content is too large")
        channels = parse_m3u(req.content)
        source_id = req.source_id or str(uuid.uuid4())
        doc = {
            "source_id": source_id,
            "kind": "m3u_file",
            "count": len(channels),
            "channels": channels,
            "updated_at": _now(),
            "expires_at": _expiry(),
        }
        await db.playlists.replace_one({"source_id": source_id}, doc, upsert=True)
        return {"source_id": source_id, "count": len(channels), "channels": channels}
    except HTTPException:
        raise
    except Exception as exc:
        logger.exception("Parse raw error")
        raise HTTPException(status_code=500, detail="Failed to parse playlist") from exc


@api_router.get("/playlist/{source_id}")
async def get_playlist(source_id: str):
    doc = await db.playlists.find_one({"source_id": source_id}, {"_id": 0})
    if not doc:
        raise HTTPException(status_code=404, detail="Playlist not found")
    expires_at = doc.get("expires_at")
    if isinstance(expires_at, str):
        try:
            expires_at = datetime.fromisoformat(expires_at)
        except ValueError:
            expires_at = None
    if isinstance(expires_at, datetime):
        if expires_at.tzinfo is None:
            expires_at = expires_at.replace(tzinfo=timezone.utc)
        if expires_at < _now():
            raise HTTPException(status_code=404, detail="Playlist not found")
    doc.pop("expires_at", None)
    return doc


@api_router.delete("/playlist/{source_id}")
async def delete_playlist(source_id: str):
    result = await db.playlists.delete_one({"source_id": source_id})
    return {"deleted": int(result.deleted_count)}


# ============== XTREAM ==============

@api_router.post("/xtream/login")
async def xtream_login(req: XtreamCredentials):
    try:
        host = _normalize_host(req.host)
        return await asyncio.to_thread(_xtream_authenticate, host, req.username, req.password)
    except HTTPException:
        raise
    except UnsafeURLError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("Xtream login error")
        raise HTTPException(status_code=502, detail=f"Xtream login failed: {exc}") from exc


@api_router.post("/xtream/load")
async def xtream_load(req: XtreamCredentials):
    """Fetch live, vod and series and normalize them into a channel list."""
    try:
        host = _normalize_host(req.host)
        await asyncio.to_thread(_xtream_authenticate, host, req.username, req.password)

        def call(action: str) -> Any:
            return _xtream_get(
                host,
                {"username": req.username, "password": req.password, "action": action},
                timeout=30,
            )

        live_cats, vod_cats, series_cats = await asyncio.gather(
            asyncio.to_thread(call, "get_live_categories"),
            asyncio.to_thread(call, "get_vod_categories"),
            asyncio.to_thread(call, "get_series_categories"),
        )
        live_streams, vod_streams, series_streams = await asyncio.gather(
            asyncio.to_thread(call, "get_live_streams"),
            asyncio.to_thread(call, "get_vod_streams"),
            asyncio.to_thread(call, "get_series"),
        )

        def cat_map(cats: Any) -> Dict[str, str]:
            if not isinstance(cats, list):
                return {}
            return {str(c.get("category_id")): str(c.get("category_name") or "") for c in cats if isinstance(c, dict)}

        live_map, vod_map, series_map = cat_map(live_cats), cat_map(vod_cats), cat_map(series_cats)
        user_q = quote(req.username, safe="")
        pass_q = quote(req.password, safe="")

        channels: List[Dict[str, Any]] = []
        if isinstance(live_streams, list):
            for s in live_streams:
                if not isinstance(s, dict):
                    continue
                sid = s.get("stream_id")
                channels.append({
                    "id": f"live-{sid}",
                    "name": s.get("name") or "Unknown",
                    "logo": s.get("stream_icon"),
                    "group": live_map.get(str(s.get("category_id"))),
                    "tvg_id": s.get("epg_channel_id"),
                    "url": f"{host}/live/{user_q}/{pass_q}/{sid}.m3u8",
                    "kind": "live",
                    "stream_id": sid,
                })
        if isinstance(vod_streams, list):
            for s in vod_streams:
                if not isinstance(s, dict):
                    continue
                sid = s.get("stream_id")
                ext = quote(str(s.get("container_extension") or "mp4"), safe="")
                channels.append({
                    "id": f"vod-{sid}",
                    "name": s.get("name") or "Unknown",
                    "logo": s.get("stream_icon"),
                    "group": vod_map.get(str(s.get("category_id"))),
                    "tvg_id": None,
                    "url": f"{host}/movie/{user_q}/{pass_q}/{sid}.{ext}",
                    "kind": "vod",
                    "stream_id": sid,
                })
        if isinstance(series_streams, list):
            for s in series_streams:
                if not isinstance(s, dict):
                    continue
                sid = s.get("series_id")
                channels.append({
                    "id": f"series-{sid}",
                    "name": s.get("name") or "Unknown",
                    "logo": s.get("cover"),
                    "group": series_map.get(str(s.get("category_id"))),
                    "tvg_id": None,
                    "url": "",
                    "kind": "series",
                    "series_id": sid,
                })

        # Not persisted server-side: the channels embed the account credentials.
        return {"source_id": str(uuid.uuid4()), "count": len(channels), "channels": channels}
    except HTTPException:
        raise
    except UnsafeURLError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("xtream load error")
        raise HTTPException(status_code=502, detail=f"Xtream load failed: {exc}") from exc


# ============== STALKER (MAC) ==============

@api_router.post("/stalker/load")
async def stalker_load(req: StalkerPortalRequest):
    try:
        result = await asyncio.to_thread(load_stalker, req.portal, req.mac)
        return result
    except UnsafeURLError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except StalkerError as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("stalker load error")
        raise HTTPException(status_code=502, detail="Stalker portal load failed") from exc


@api_router.post("/stalker/link")
async def stalker_link(req: StalkerLinkRequest):
    try:
        url = await asyncio.to_thread(resolve_stalker_link, req.portal, req.mac, req.kind, req.cmd)
        return {"url": url}
    except UnsafeURLError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except StalkerError as exc:
        raise HTTPException(status_code=502, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("stalker link error")
        raise HTTPException(status_code=502, detail="Stalker link resolution failed") from exc


# ============== APP SETUP ==============

app.include_router(api_router)

app.add_middleware(
    CORSMiddleware,
    allow_origins=ALLOWED_ORIGINS,
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Content-Type", "X-API-Key"],
)
