# JARVIS IPTV (V36.2)

IPTV HUD player pentru Android TV / Xiaomi TV Box și telefon: playlist-uri **M3U**, conturi **Xtream Codes** și portaluri **Stalker/MAG cu adresă MAC**, cu redare HLS în aplicație sau în **VLC / alt player extern**.

## Ce știe să facă

- Încarcă surse: **M3U din URL direct în aplicație** (fără server; câmp **MAC opțional** pentru linkuri M3U cu MAC — trimite User-Agent/Referer/Cookie de MAG), fișier `.m3u` local (parsat local), Xtream (host/user/par), **Stalker Portal cu MAC** (`portal.php` / `server/load.php`).
- Liste Live / VOD / Serii cu căutare, filtre pe categorii și favorite (ID-uri stabile pentru M3U, deci favoritele rezistă la re-încărcare).
- Player intern (expo-video, HLS) + butoane **VLC** și **ALTE PLAYERE** (chooser Android: VLC, MX Player, Kodi, Just Player etc.).
- Navigare cu telecomanda (D-pad) pentru Android TV: inel de focus vizibil, butoane focusabile, `play/pause` de pe telecomandă.
- Credențiale (parolă Xtream, MAC Stalker) salvate în **SecureStore** (Keychain / EncryptedSharedPreferences), nu în AsyncStorage.
- URL-ul serverului se poate schimba din aplicație: tab **SRC → SERVER URL** (util ca să nu rebuiltuiești APK-ul când schimbi IP-ul din LAN).

## Structură

```
backend/   FastAPI + MongoDB (Motor): parser M3U, Xtream, Stalker client, SSRF guard
frontend/  Expo SDK 54 + React Native TV (react-native-tvos), expo-router
.github/   CI: teste backend, typecheck frontend, APK Android (TV + telefon)
```

## Backend — pornire locală

```bash
cd backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env          # editează MONGO_URL / DB_NAME / API_KEY
uvicorn server:app --host 0.0.0.0 --port 8000
```

Necesită MongoDB pornit pe `MONGO_URL` (implicit `mongodb://localhost:27017`).

Variabile utile din `backend/.env`:

| Variabilă | Rol |
|---|---|
| `API_KEY` | dacă e setată, toate apelurile `/api/*` (în afară de `GET /api/`) cer headerul `X-API-Key` |
| `ALLOWED_ORIGINS` | CORS (implicit `*`; fără credentials) |
| `PLAYLIST_CACHE_DAYS` | câte zile păstrează playlists M3U în Mongo (TTL index) |
| `ALLOW_PRIVATE_URLS` | `1` permite backend-ului să facă fetch la IP-uri din LAN (implicit blocate — protecție SSRF) |

Endpointuri:

- `GET /api/` — health
- `POST /api/playlist/parse` `{url}` · `POST /api/playlist/parse-raw` `{content}` · `GET /api/playlist/{id}` · `DELETE /api/playlist/{id}`
- `POST /api/xtream/login` · `POST /api/xtream/load` (credențiale Xtream)
- `POST /api/stalker/load` `{portal, mac}` → canale + `account`
- `POST /api/stalker/link` `{portal, mac, kind, cmd}` → `{url}` (link de redare rezolvat prin `create_link`)

Teste:

```bash
pytest backend/tests -q
```

## Frontend — dezvoltare

```bash
cd frontend
yarn install
cp .env.example .env   # EXPO_PUBLIC_BACKEND_URL=http://IP-ul-PC-ului:8000
yarn start
```

Pentru TV box, `EXPO_PUBLIC_BACKEND_URL` poate fi lăsat gol: pui adresa din **SRC → SERVER URL** direct pe tv box (ex. `http://192.168.1.10:8000`).

Note TV:
- `app.json` folosește `react-native-tvos` + `@react-native-tvos/config-tv` (banner TV, iconiță, leanback, fără touchscreen obligatoriu) și `expo-build-properties` cu `usesCleartextTraffic` pentru stream-uri HTTP.
- Pluginul local `plugins/withJarvisAndroid.js` adaugă `<queries>` pentru VLC / MX / Kodi / Just Player (Android 11+).

## APK Android (TV + telefon)

Workflow-ul `.github/workflows/android.yml` rulează la push/PR și produce artifactul **`jarvis-iptv-apk`** (`app-release.apk`, semnat cu cheia debug de template — instalabil cu `adb install -r` sau direct pe TV box).

Opțional, în GitHub → Settings → Variables poți seta:
- `EXPO_PUBLIC_BACKEND_URL` — adresa backend-ului inclusă implicit în APK
- `EXPO_PUBLIC_API_KEY` — cheia API dacă backend-ul are `API_KEY` setat

Build local (necesită JDK 17 + Android SDK):

```bash
cd frontend
yarn install
npx expo prebuild --platform android --no-install --clean
cd android && ./gradlew assembleRelease
```

## Instalare pe Xiaomi TV Box

1. Descarcă artifactul **`jarvis-iptv-apk`** din run-ul GitHub Actions (secțiunea Artifacts) și dezarhivează `app-release.apk`.
2. Pornește backend-ul pe PC (sau orice device din rețeaua locală) cu `uvicorn server:app --host 0.0.0.0 --port 8000`.
3. Instalează APK-ul: `adb connect <IP-tv-box>:5555` apoi `adb install -r app-release.apk` (sau copiază APK-ul pe USB).
4. Deschide aplicația → tab **SRC** → pune în **SERVER URL** `http://<IP-PC>:8000` → **SAVE SERVER URL**.
5. Alege modul **M3U**, **XTREAM** sau **STALKER MAC** și încarcă sursa. La M3U poți completa și un **MAC opțional** dacă linkul e unul „M3U cu MAC” (portal MAG). În lista de canale, OK pe card pornește player-ul intern; butonul **VLC** trimite stream-ul direct în VLC, **ALTE PLAYERE** deschide selectorul Android (MX Player, Kodi, Just Player etc.).

## Limitări cunoscute

- Seriile (Xtream/Stalker) apar în listă, dar nu rezolvă încă episoadele — afișează un mesaj clar la selectare.
- Unele portaluri Stalker cer User-Agent/Referer la redare; dacă player-ul intern refuză, încearcă VLC.
- Stream-urile MPEG-TS peste HTTP pot merge doar în VLC, nu în expo-video.

## Notă securitate

- Backend-ul blochează schemele non-http(s), hostname-urile locale și IP-urile private/rezervate (inclusiv redirect-uri); `ALLOW_PRIVATE_URLS=1` relaxează doar dacă ai nevoie de surse din LAN.
- Playlist-urile Xtream/Stalker nu sunt persistate în Mongo (URL-urile conțin credențiale); doar cache-ul M3U se salvează, cu TTL.
- Credențialele sursei stau pe device în SecureStore.
