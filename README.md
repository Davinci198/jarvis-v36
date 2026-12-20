# JARVIS IPTV (V36.2)

IPTV HUD player pentru Android TV / Xiaomi TV Box și telefon: playlist-uri **M3U**, conturi **Xtream Codes** și portaluri **Stalker/MAG cu adresă MAC**, cu redare HLS în aplicație sau în **VLC / alt player extern**.

## Ce știe să facă

- Încarcă surse **direct în aplicație, fără server**: **M3U din URL** (câmp **MAC opțional** — sau MAC detectat automat din link — pentru linkuri „M3U cu MAC”; trimite User-Agent/Referer/Cookie de MAG), fișier `.m3u` local (parsat local), **Xtream** (host/user/par), **Stalker Portal cu MAC** (`portal.php` / `server/load.php`: handshake, profile, liste live/VOD/serii, `create_link`).
- Liste Live / VOD / Serii cu căutare, filtre pe categorii și favorite (ID-uri stabile pentru M3U, deci favoritele rezistă la re-încărcare).
- Player intern (expo-video, HLS) + butoane **VLC** și **ALTE PLAYERE** (chooser Android: VLC, MX Player, Kodi, Just Player etc.).
- Navigare cu telecomanda (D-pad) pentru Android TV: inel de focus vizibil, butoane focusabile, `play/pause` de pe telecomandă.
- Credențiale (parolă Xtream, MAC Stalker) salvate în **SecureStore** (Keychain / EncryptedSharedPreferences), nu în AsyncStorage.
- Aplicația e complet standalone: nu are nevoie de server/backend și nu cere nicio adresă de server.

## Android nativ (Kotlin) — build curent

Aplicația Android este acum nativă în **Kotlin + Jetpack Compose** (telefon + Android TV), în `android-native/`, cu același pachet `com.jarvis.iptv`, nume „JARVIS IPTV”, `versionName 55.0.0` / `versionCode 55`. Înlocuiește frontend-ul Expo/React Native (păstrat deocamdată în `frontend/` și `backend/` ca istoric, până la decizia de ștergere).

- Sursele M3U / Xtream / Stalker rulează direct pe dispozitiv (OkHttp); fără server.
- Persistență criptată AES-GCM cu cheie Android Keystore: sursa activă, cache-ul de canale (`channels.enc` atomic), favoritele, grupurile ascunse și draftul formularului SRC (inclusiv MAC/portal tastat chiar dacă încărcarea eșuează).
- Player intern Media3 ExoPlayer (HLS incl.) + VLC / chooser; navigare D-pad pentru Android TV. Redarea pornește implicit pe ecran complet, cu controale suprapuse care se ascund automat (OK/atingere le afișează; NORMAL revine la interfața cu detalii). În fullscreen, cu controalele ascunse: **←** deschide lista de canale, **↑ / ↓** schimbă canalul anterior/următor (cu wrap-around), **OK** afișează controalele; în lista de canale **↑ / ↓** selectează, **OK** pornește canalul, **←** închide lista. Butonul **PIP** intră în Picture-in-Picture, iar pe Android 12+ redarea intră automat în PiP la apăsarea Home. La lansarea VLC / altui player extern, playerul intern este pus pe pauză ca să nu se audă două canale simultan.
- Panou lateral cu grupe în ordinea providerului, ascundere grupe pe LIVE/VOD/SERIES și selecție multiplă (OK = meniu grup, ține apăsat OK = selecție multiplă).
- Lista de canale: bara de căutare este în colțul dreapta-sus, sub contorul de canale, ca navigarea D-pad în jos să ajungă direct în listă.
- Istoric vizualizare: tab **ISTORIC** în panou / lista de taburi, cu cele mai recente canale pornite primele (max. 100, fără duplicate), salvat criptat pe dispozitiv; OK pornește canalul din lista curentă, butonul **ȘTERGE** golește istoricul.
- Actualizare direct din aplicație (SRC → ACTUALIZARE APLICAȚIE): verifică ultimul GitHub Release, descarcă APK-ul semnat și deschide instalatorul Android.

Build APK se face **doar în CI** prin `.github/workflows/android-native.yml` (push pe `main`/`feat/**`/`fix/**`, PR sau `workflow_dispatch`), care rulează `testDebugUnitTest` + `assembleRelease` și încarcă artifactul **`jarvis-iptv-kotlin-apk`** (`app-release.apk`). Pe push în `main`, jobul `release` publică automat release-ul GitHub `v<versionCode>` cu APK-ul folosit de actualizarea din aplicație.

Semnarea release folosește patru secrete GitHub Actions:

| Secret | Rol |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | keystore-ul de sideload (JKS, base64) |
| `ANDROID_KEYSTORE_PASSWORD` | parola keystore-ului |
| `ANDROID_KEY_ALIAS` | alias-ul cheii |
| `ANDROID_KEY_PASSWORD` | parola cheii |

Același keystore este folosit la fiecare build, deci `adb install -r` peste o versiune anterioară păstrează datele. Workflow-ul vechi React Native (`.github/workflows/android.yml`) a rămas doar pe `workflow_dispatch` ca referință istorică.

Instalare pe telefon/emulator/TV box:

```bash
adb install -r app-release.apk
```

Verificare locală (opțional; necesită JDK 21 + Android SDK platform 36): `cd android-native && ./gradlew testDebugUnitTest` — build-ul APK rămâne exclusiv în CI.

## Structură

```
backend/         FastAPI + MongoDB (Motor) — opțional/legacy; aplicația mobilă nu îl mai folosește
android-native/  aplicația Android nativă Kotlin + Jetpack Compose (telefon + Android TV)
frontend/        Expo SDK 54 + React Native TV (react-native-tvos) — legacy, până la decizia de ștergere
.github/         CI: Android native (Kotlin), RN legacy (manual dispatch)
```

## Backend — opțional (legacy)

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
| `ALLOWED_ORIGINS` | listă explicită de origini CORS permise (implicit niciuna; `*` este ignorat) |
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

## Frontend legacy (Expo / React Native)

> Secțiunile de mai jos descriu frontend-ul React Native păstrat ca referință istorică până la decizia de ștergere. Build-ul curent Android este cel nativ Kotlin din secțiunea de sus.

```bash
cd frontend
yarn install
yarn start
```

Nu e nevoie de `.env` sau de niciun server: toate sursele (M3U, fișier local, Xtream, Stalker MAC) se încarcă direct pe device.

Note TV:
- `app.json` folosește `react-native-tvos` + `@react-native-tvos/config-tv` (banner TV, iconiță, leanback, fără touchscreen obligatoriu) și `expo-build-properties` cu `usesCleartextTraffic` pentru stream-uri HTTP.
- Pluginul local `plugins/withJarvisAndroid.js` adaugă `<queries>` pentru VLC / MX / Kodi / Just Player (Android 11+).

## APK Android (TV + telefon)

Workflow-ul `.github/workflows/android.yml` rulează la push/PR și produce artifactul **`jarvis-iptv-apk`** (`app-release.apk`, semnat cu cheia debug de template — instalabil cu `adb install -r` sau direct pe TV box).

Build local (necesită JDK 17 + Android SDK):

```bash
cd frontend
yarn install
npx expo prebuild --platform android --no-install --clean
cd android && ./gradlew assembleRelease
```

## Instalare pe Xiaomi TV Box

1. Descarcă artifactul **`jarvis-iptv-apk`** din run-ul GitHub Actions (secțiunea Artifacts) și dezarhivează `app-release.apk`.
2. Instalează APK-ul: `adb connect <IP-tv-box>:5555` apoi `adb install -r app-release.apk` (sau copiază APK-ul pe USB).
3. Deschide aplicația → tab **SRC** → alege modul **M3U**, **XTREAM** sau **STALKER MAC** și încarcă sursa (nu trebuie nicio adresă de server). La M3U poți completa și un **MAC opțional** dacă linkul e unul „M3U cu MAC” (portal MAG). În lista de canale, OK pe card pornește player-ul intern; butonul **VLC** trimite stream-ul direct în VLC, **ALTE PLAYERE** deschide selectorul Android (MX Player, Kodi, Just Player etc.).

## Limitări cunoscute

- Seriile (Xtream/Stalker) apar în listă, dar nu rezolvă încă episoadele — afișează un mesaj clar la selectare.
- Unele portaluri Stalker cer User-Agent/Referer la redare; dacă player-ul intern refuză, încearcă VLC.
- Stream-urile MPEG-TS peste HTTP pot merge doar în VLC, nu în expo-video.

## Notă securitate

- Aplicația încarcă sursele direct pe device: acceptă doar linkuri `http(s)`; datele nu trec prin niciun server intermediar.
- Channel URL-urile Xtream (care conțin user/par) sunt redactate în AsyncStorage; credențialele sursei stau în SecureStore.
- Backend-ul opțional păstrează protecțiile SSRF (`ALLOW_PRIVATE_URLS=1` relaxează doar dacă ai nevoie de surse din LAN) și nu persistă playlist-uri Xtream/Stalker în Mongo.
