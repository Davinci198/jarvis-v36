# JARVIS CENTER V36.1 — IPTV HUD PRO (Mobile)

## Overview
A cyber/HUD themed IPTV player mobile app inspired by the JARVIS CENTER V36.1 web HUD. Lets users ingest M3U playlists (URL or local file) or Xtream Codes credentials, browse Live TV / VOD / Series, pin favorites, search & filter by category, and play streams via expo-video (HLS supported).

## Stack
- **Frontend**: Expo Router (file-based), React Native, expo-video, expo-document-picker, AsyncStorage, @expo/vector-icons, SpaceMono font
- **Backend**: FastAPI + Motor (MongoDB) for M3U parsing & Xtream API proxy

## Routes
- `/(tabs)/live` — Live TV channel list
- `/(tabs)/vod` — Movies (VOD)
- `/(tabs)/series` — Series catalog
- `/(tabs)/favorites` — Pinned favorites
- `/(tabs)/sources` — Add / manage M3U URL, M3U file, Xtream credentials
- `/player` — Full-screen video player modal

## Backend API
- `GET  /api/` — health
- `POST /api/playlist/parse` — body `{url}` → parsed M3U channels (cached in mongo)
- `POST /api/playlist/parse-raw` — body `{content}` → parse uploaded file content
- `GET  /api/playlist/{source_id}` — fetch cached playlist
- `POST /api/xtream/login` — validate Xtream creds
- `POST /api/xtream/load` — fetch live/vod/series and normalize into Channel list

## Features
- M3U URL & raw M3U content parsing on backend (faster than client, handles redirects + UA)
- Xtream Codes full sync (live + vod + series + categories)
- Local cache via AsyncStorage (source config + channels + favorites)
- Sticky cyber HUD header with status dot, screen title, count
- Sticky horizontal category chip row (36pt chips, 56pt row, never wraps)
- Real-time client-side search filter
- Favorites toggle per channel
- expo-video player with HLS support, loading/error overlays, HUD telemetry (engine status, URL, kind)

## Known Limitations
- Some IPTV streams use MPEG-TS over HTTP which is not natively supported by expo-video on iOS/Android. HLS (.m3u8) streams work reliably.
- Series episode resolution not implemented yet — series cards open without a stream URL.

## Smart Enhancement
The on-device cache means returning users see their playlist instantly without re-parsing — critical for IPTV power users with large 10k+ channel lists.
