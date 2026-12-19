# JARVIS IPTV V36.2 — plan (securitate, Stalker MAC, TV, VLC, curățenie)

> Executat direct în sesiune (hotărâre utilizator: „fix it, all in one").

**Goal:** repar toate problemele găsite în analiză, adaug surse Stalker/MAG cu MAC, player extern VLC și navigare D-pad fluidă pe Xiaomi TV Box.

**Architecture:**
- Backend FastAPI modular: `security.py` (SSRF guard + fetch mărginit), `m3u.py` (parser + ID stabil), `stalker.py` (handshake/profile/get_all_channels/create_link), `server.py` (rute, API key, CORS, cache TTL, ștergere).
- Frontend expo-router pe `react-native-tvos`: surse M3U/XTREAM/STALKER, SecureStore, `apiRequest`, `FPressable` cu focus ring, player intern + intents Android (VLC/chooser), URL server editabil în app.
- CI unic `.github/workflows/android.yml`: pytest backend, `tsc --noEmit`, `expo prebuild` + `gradlew assembleRelease` → artifact APK.

**Tech Stack:** FastAPI 0.110, Motor/Mongo, requests + httpx TestClient; Expo SDK 54, RN 0.81.5 TV fork, expo-video, expo-intent-launcher, expo-secure-store, expo-build-properties.

## Global Constraints
- Fără push pe `main`; branch `feat/tv-stalker-security` + PR.
- Fără secrete în repo; `.env` ignorat, `.env.example` commis.
- Build local APK doar în CI GitHub (regula Termux).

## Tasks
1. **Repo hygiene** — scoate `.metro-cache` (298 MB), `.env`, workflows template, scripturi Emergent; `.gitignore`; README.
2. **Backend security** — SSRF guard (scheme, hostname, IP privat/rezervat, redirect per hop, size cap), API key middleware, CORS fără `*`+credentials, credențiale Xtream nepersistate, 401 la auth Xtream, cache M3U cu TTL + DELETE.
3. **M3U parser** — EXTINF fără virgulă, `#EXTGRP`, nume cu virgulă, detect_kind pe cuvinte întregi, ID stabil hash.
4. **Stalker MAC** — `normalize_mac`, `normalize_portal`, handshake/get_profile, listă live/vod/series, `create_link` cu retry, endpointuri `/api/stalker/load` și `/api/stalker/link`, cache token în memorie.
5. **Frontend stare** — `apiRequest` cu timeout/eroare, backend URL runtime, SecureStore pentru sursă, `loadStalker`, `resolveStreamUrl`, clear source cu DELETE backend.
6. **Frontend UI** — al 3-lea mod STALKER MAC, `FPressable` focus ring, text mai mare, card-uri focusabile, notice pentru serii.
7. **Player** — resolve lazy pentru Stalker, HUD cu URL mascat, butoane VLC + chooser (`expo-intent-launcher`), play/pause din telecomandă, TVFocusGuideView.
8. **TV config** — react-native-tvos, config-tv banner/icon, usesCleartextTraffic, plugin `<queries>` playere.
9. **Tests + CI** — pytest self-contained (fakes), workflow Android APK + typecheck.

## Review Focus
- Hostname public care rezolvă în IP privat → blocat (`test_blocks_hostname_resolving_to_private`).
- Redirect 302 de la URL public la `127.0.0.1` → blocat (`test_safe_get_blocks_redirect_to_private_ip`).
- Favorite M3U după re-parse → ID identic (`test_ids_are_stable_across_parses`).
- Stalker: profil gol/blocked, token expirat la create_link (retry), MAC invalid (`test_stalker.py`).
- Serii fără stream → mesaj clar în UI, nu crash.
