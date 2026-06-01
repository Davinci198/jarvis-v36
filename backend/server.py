from fastapi import FastAPI, APIRouter, HTTPException
from dotenv import load_dotenv
from starlette.middleware.cors import CORSMiddleware
from motor.motor_asyncio import AsyncIOMotorClient
import os
import re
import logging
import asyncio
from pathlib import Path
from pydantic import BaseModel, Field
from typing import List, Optional, Dict, Any
import uuid
from datetime import datetime, timezone
import requests
from urllib.parse import urlencode

ROOT_DIR = Path(__file__).parent
load_dotenv(ROOT_DIR / '.env')

mongo_url = os.environ['MONGO_URL']
client = AsyncIOMotorClient(mongo_url)
db = client[os.environ['DB_NAME']]

app = FastAPI()
api_router = APIRouter(prefix="/api")


# ============== MODELS ==============

class M3UParseRequest(BaseModel):
    url: str
    source_id: Optional[str] = None


class M3URawRequest(BaseModel):
    content: str
    source_id: Optional[str] = None


class XtreamLoginRequest(BaseModel):
    host: str
    username: str
    password: str


class Channel(BaseModel):
    id: str
    name: str
    url: str
    logo: Optional[str] = None
    group: Optional[str] = None
    tvg_id: Optional[str] = None
    kind: str = "live"  # live | vod | series


# ============== M3U PARSER ==============

EXTINF_RE = re.compile(r'#EXTINF:(-?\d+)?\s*(.*?),(.*)', re.IGNORECASE)
ATTR_RE = re.compile(r'([a-zA-Z0-9\-]+)="([^"]*)"')


def detect_kind(group: str, url: str) -> str:
    g = (group or "").lower()
    u = (url or "").lower()
    if any(k in g for k in ["series", "serial", "tv show", "show"]):
        return "series"
    if any(k in g for k in ["vod", "movie", "film", "cinema"]):
        return "vod"
    if u.endswith((".mp4", ".mkv", ".avi")):
        return "vod"
    return "live"


def parse_m3u(content: str) -> List[Dict[str, Any]]:
    channels: List[Dict[str, Any]] = []
    lines = content.splitlines()
    current: Optional[Dict[str, Any]] = None
    for raw in lines:
        line = raw.strip()
        if not line:
            continue
        if line.startswith("#EXTINF"):
            m = EXTINF_RE.match(line)
            if not m:
                continue
            attrs_part = m.group(2) or ""
            name = (m.group(3) or "").strip()
            attrs = dict(ATTR_RE.findall(attrs_part))
            current = {
                "id": str(uuid.uuid4()),
                "name": name or attrs.get("tvg-name", "Unknown"),
                "logo": attrs.get("tvg-logo"),
                "group": attrs.get("group-title"),
                "tvg_id": attrs.get("tvg-id"),
                "url": "",
            }
        elif line.startswith("#"):
            continue
        else:
            if current is not None:
                current["url"] = line
                current["kind"] = detect_kind(current.get("group") or "", line)
                channels.append(current)
                current = None
    return channels


# ============== ROUTES ==============

@api_router.get("/")
async def root():
    return {"message": "JARVIS CENTER API ONLINE", "version": "V36.1"}


@api_router.post("/playlist/parse")
async def parse_playlist_from_url(req: M3UParseRequest):
    try:
        # Use asyncio.to_thread for requests
        def fetch():
            r = requests.get(req.url, timeout=30, headers={
                "User-Agent": "VLC/3.0.18 LibVLC/3.0.18"
            })
            r.raise_for_status()
            return r.text

        content = await asyncio.to_thread(fetch)
        channels = parse_m3u(content)

        source_id = req.source_id or str(uuid.uuid4())
        doc = {
            "source_id": source_id,
            "url": req.url,
            "kind": "m3u_url",
            "count": len(channels),
            "channels": channels,
            "updated_at": datetime.now(timezone.utc).isoformat(),
        }
        await db.playlists.replace_one({"source_id": source_id}, doc, upsert=True)

        return {
            "source_id": source_id,
            "count": len(channels),
            "channels": channels,
        }
    except requests.RequestException as e:
        raise HTTPException(status_code=502, detail=f"Failed to fetch playlist: {str(e)}")
    except Exception as e:
        logger.exception("Parse error")
        raise HTTPException(status_code=500, detail=str(e))


@api_router.post("/playlist/parse-raw")
async def parse_playlist_raw(req: M3URawRequest):
    try:
        channels = parse_m3u(req.content)
        source_id = req.source_id or str(uuid.uuid4())
        doc = {
            "source_id": source_id,
            "kind": "m3u_file",
            "count": len(channels),
            "channels": channels,
            "updated_at": datetime.now(timezone.utc).isoformat(),
        }
        await db.playlists.replace_one({"source_id": source_id}, doc, upsert=True)
        return {"source_id": source_id, "count": len(channels), "channels": channels}
    except Exception as e:
        raise HTTPException(status_code=500, detail=str(e))


@api_router.get("/playlist/{source_id}")
async def get_playlist(source_id: str):
    doc = await db.playlists.find_one({"source_id": source_id}, {"_id": 0})
    if not doc:
        raise HTTPException(status_code=404, detail="Playlist not found")
    return doc


# ============== XTREAM ==============

def xtream_url(host: str, path: str = "", params: Optional[Dict[str, Any]] = None) -> str:
    base = host.rstrip("/")
    if not base.startswith(("http://", "https://")):
        base = "http://" + base
    if path:
        url = f"{base}/{path.lstrip('/')}"
    else:
        url = base
    if params:
        url += "?" + urlencode(params)
    return url


@api_router.post("/xtream/login")
async def xtream_login(req: XtreamLoginRequest):
    try:
        def fetch():
            url = xtream_url(req.host, "player_api.php", {
                "username": req.username,
                "password": req.password,
            })
            r = requests.get(url, timeout=20)
            r.raise_for_status()
            return r.json()

        info = await asyncio.to_thread(fetch)
        if not info.get("user_info") or info.get("user_info", {}).get("auth") == 0:
            raise HTTPException(status_code=401, detail="Invalid Xtream credentials")
        return info
    except HTTPException:
        raise
    except Exception as e:
        raise HTTPException(status_code=502, detail=f"Xtream login failed: {str(e)}")


@api_router.post("/xtream/load")
async def xtream_load(req: XtreamLoginRequest):
    """Fetch live, vod, series and build channel list."""
    try:
        def call(action: str):
            url = xtream_url(req.host, "player_api.php", {
                "username": req.username,
                "password": req.password,
                "action": action,
            })
            r = requests.get(url, timeout=30)
            r.raise_for_status()
            return r.json()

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

        host = req.host.rstrip("/")
        if not host.startswith(("http://", "https://")):
            host = "http://" + host

        def cat_map(cats):
            return {str(c.get("category_id")): c.get("category_name") for c in (cats or [])}

        live_cat_map = cat_map(live_cats)
        vod_cat_map = cat_map(vod_cats)
        series_cat_map = cat_map(series_cats)

        channels: List[Dict[str, Any]] = []

        for s in (live_streams or []):
            sid = s.get("stream_id")
            channels.append({
                "id": f"live-{sid}",
                "name": s.get("name") or "Unknown",
                "logo": s.get("stream_icon"),
                "group": live_cat_map.get(str(s.get("category_id"))),
                "tvg_id": s.get("epg_channel_id"),
                "url": f"{host}/live/{req.username}/{req.password}/{sid}.m3u8",
                "kind": "live",
                "stream_id": sid,
            })

        for s in (vod_streams or []):
            sid = s.get("stream_id")
            ext = s.get("container_extension") or "mp4"
            channels.append({
                "id": f"vod-{sid}",
                "name": s.get("name") or "Unknown",
                "logo": s.get("stream_icon"),
                "group": vod_cat_map.get(str(s.get("category_id"))),
                "url": f"{host}/movie/{req.username}/{req.password}/{sid}.{ext}",
                "kind": "vod",
                "stream_id": sid,
            })

        for s in (series_streams or []):
            sid = s.get("series_id")
            channels.append({
                "id": f"series-{sid}",
                "name": s.get("name") or "Unknown",
                "logo": s.get("cover"),
                "group": series_cat_map.get(str(s.get("category_id"))),
                "url": "",  # Series needs episodes resolution
                "kind": "series",
                "series_id": sid,
            })

        source_id = f"xtream-{req.host}-{req.username}"
        doc = {
            "source_id": source_id,
            "kind": "xtream",
            "host": host,
            "username": req.username,
            "count": len(channels),
            "channels": channels,
            "updated_at": datetime.now(timezone.utc).isoformat(),
        }
        await db.playlists.replace_one({"source_id": source_id}, doc, upsert=True)

        return {"source_id": source_id, "count": len(channels), "channels": channels}
    except Exception as e:
        logger.exception("xtream load error")
        raise HTTPException(status_code=502, detail=f"Xtream load failed: {str(e)}")


# ============== APP SETUP ==============

app.include_router(api_router)

app.add_middleware(
    CORSMiddleware,
    allow_credentials=True,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s - %(name)s - %(levelname)s - %(message)s'
)
logger = logging.getLogger(__name__)


@app.on_event("shutdown")
async def shutdown_db_client():
    client.close()
