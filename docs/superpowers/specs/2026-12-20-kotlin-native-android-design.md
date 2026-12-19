# Design: JARVIS IPTV nativ Android în Kotlin

Data: 2026-12-20
Status: draft pentru aprobare (înainte de planul de implementare)

## 1. Intent și de ce

Aplicația actuală este un client IPTV Expo/React Native (react-native-tvos) cu 5 taburi, player video, clienți M3U/Xtream/Stalker direct pe dispozitiv și suport D-pad. Problemele recurente — pagina albă la schimbarea taburilor/reluarea din fundal, fragilitatea dependențelor Expo/RN și patch-urile de lockfile — vin din stratul React Native, nu din logica IPTV.

Scopul este o aplicație **Android nativă, doar pentru telefon și Android TV**, scrisă în **Kotlin + Jetpack Compose**, cu aceleași funcții, aceeași temă vizuală JARVIS HUD și fără backend. Nu folosim iOS și nu păstrăm Web/iOS.

Criteriul de reușită: aplicația pornește mereu direct în conținut, fără pagină albă, salvează și restoarează sursele (inclusiv MAC-ul introdus) după restart, redă stream-uri live/VOD, iar build-ul APK se face în CI GitHub Actions.

## 2. Goals / Non-goals / Anti-goals

**Goals**
- Înlocuire completă a frontend-ului RN cu o aplicație Android Kotlin single-activity.
- Păstrarea tuturor funcțiilor actuale: M3U URL (+ MAC opțional), M3U fișier local, Xtream, Stalker MAC, Live/VOD/Series/FAVS/SRC, căutare, filtre pe grup, favorite, player intern, player extern (VLC + chooser), HUD, D-pad/touch.
- Persistență fiabilă: sursa activă, canalele, favoritele și ciorna formularului SRC (inclusiv MAC/portal introduse chiar dacă încărcarea eșuează) supraviețuiesc unui restart.
- Fără `react-native-screens`/Expo; taburile sunt randate direct în Compose, deci nu mai există detașare de fragmente native care să lase zona de conținut goală.
- Build CI reproductibil, APK descărcabil din artifact.

**Non-goals**
- iOS, web, Expo Go, backend FastAPI/Mongo.
- Rezolvarea episoadelor de seriale (aceeași limitare ca acum: cardurile de seriale fără stream afișează mesaj clar).
- Migrarea automată a datelor din instalarea RN existentă (se acceptă o instalare curată; păstrăm totuși același `applicationId` și putem folosi același nume de aplicație).
- Funcții noi necerute (EPG, catch-up, înregistrare).

**Anti-goals**
- Să reintroducem un server/URL de server în aplicație.
- Să salvăm credențe/MAC în clar sau să le scriem în logcat.
- Să pornim rescrierea înainte de aprobarea acestui design și a planului.

## 3. Constraints

- Android only; telefon + Android TV; pachet `com.jarvis.iptv`, nume „JARVIS IPTV”.
- `minSdk 24`; `compileSdk`/`targetSdk` = versiunea stabilă disponibilă pe runnerul CI la implementare (35/36). `usesCleartextTraffic=true` este necesar pentru stream-uri/portaluri HTTP; se acceptă HTTP doar către hosturile introduse de utilizator.
- Fără secrete în repo; semnare release cu debug keystore în CI pentru sideload până când există secrete de keystore (nu blocăm livrarea APK).
- Build-uri APK doar în CI, nu local pe Termux (regula existentă); testele unitare pot rula în CI.
- Orice push pe remote declanșează rutina Suricode; găsirile noi se rezolvă și se documentează în `shuricode-findings.md`.
- Nu se face merge pe `main` fără confirmarea explicită a utilizatorului.

## 4. Abordări considerate

1. **Kotlin nativ + Compose (aleasă)** — proiect Android Gradle separat în `android-native/`, single-activity, Compose/Compose for TV, Media3 ExoPlayer, OkHttp, kotlinx.serialization, Coil, stocare criptată cu Android Keystore. Elimină complet clasa de bug-uri RN/Expo, are control direct asupra focusului TV și playerului. Cost: rescriere reală a celor ~3.800 de linii TS/TSX, risc de regresii până la paritate.
2. **Stabilizare RN (respinsă ca direcție)** — `detachInactiveScreens={false}`, fix draft SRC, patch-uri de dependențe. Rapid, dar rămâne fragilitatea Expo/RN și datoria de patch-uri.
3. **Hibrid RN + module Kotlin (respins)** — navetă nativă doar pentru ecranele problemă. Complexitate dublă (JS + Kotlin + Gradle), fără beneficiul eliminării stack-ului RN.

Utilizatorul a ales abordarea 1 și a confirmat că nu folosim iOS.

## 5. Arhitectură și structură

**Branch și layout**
- Branch nou `feat/kotlin-native`, pornind de la `feat/tv-stalker-security` (are curățenia repo, specificațiile de securitate și aplicația RN funcțională ca referință/fallback). PR #1 rămâne separat și necontopit.
- Proiect nou în `android-native/` cu Gradle KTS: `settings.gradle.kts`, `build.gradle.kts`, `app/`, `gradle/libs.versions.toml`, `gradlew` + wrapper. Codul sursă în `app/src/main/java/com/jarvis/iptv/` (sau `kotlin/`).
- Pe acest branch, workflow-ul vechi `.github/workflows/android.yml` se păstrează doar cu `workflow_dispatch` (fallback manual), iar noul `.github/workflows/android-native.yml` rulează la push/PR: JDK 17, Gradle cache, `./gradlew testDebugUnitTest assembleRelease`, upload artifact `jarvis-iptv-kotlin-apk` (`android-native/app/build/outputs/apk/release/app-release.apk`).
- Semnare: workflow-ul decodează un keystore stabil de debug/sideload din secrete GitHub Actions (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) și semnează release-ul cu el, ca `adb install -r` să păstreze datele între build-uri CI succesive; secretele nu ajung în repo. Dacă secretele lipsesc, workflow-ul eșuează explicit în loc să schimbe identitatea de semnare.
- Release: `versionName "37.0.0"`, `versionCode 37`, `applicationId "com.jarvis.iptv"`; `assembleRelease` semnat cu keystore-ul de sideload, `isMinifyEnabled=false` inițial pentru diagnostic clar; fără backend.

**Straturi**
- `data/model`: `Channel` (id, name, url, logo, group, tvgId, kind live/vod/series, streamId, seriesId, cmd, stalker), `SourceConfig` sealed (M3uUrl(url, mac), M3uFile, Xtream(host, username, password), Stalker(portal, mac), toate cu `sourceId`), `FormDraft` (mode + toate câmpurile formularelor), `LoadError`.
- `data/remote`: clienți OkHttp separați pentru M3U, Xtream, Stalker; portarea fidelă a logicii din `frontend/src/utils/{m3u,xtream,stalker,http}.ts` (parser EXTINF/#EXTGRP, ID stabil, detectare tip canal, handshake/profile/get_all_channels/create_link, token cache + retry la expirare, redactare/restaurare credențe Xtream). Timeout conectare 15s, citire până la 90s; redirect-uri permise; limită răspuns playlist 25MB; doar scheme `http`/`https`; antete User-Agent/Referer/Cookie MAG ca în implementarea actuală.
- `data/repository`: `SourceRepository` coordonează încărcarea, persistarea atomică și restaurarea; expune `StateFlow<SourceState>` (source, channels, favorites, loading, error, hydrated). `PlayerRepository`/ViewModel rezolvă URL-ul de stream (direct sau Stalker `create_link`) la cerere.
- `ui`: ecrane Compose + ViewModel-uri; `AppContainer` manual (fără Hilt/Dagger) pentru dependențe.
- Navigare: un singur `NavHost` cu rutele `tabs` și `player`. În `tabs`, taburile sunt randate condiționat în Compose (LIVE/VOD/SERIES/FAVS/SRC) cu stare păstrată în ViewModel; nu există containere/fragmente native detașabile. Player-ul este destinație separată full-screen.

**Biblioteci**
- Compose BOM + Material3, Compose for TV (`androidx.tv:tv-foundation`, `androidx.tv:tv-material`), `activity-compose`, `lifecycle-viewmodel-compose`, `navigation-compose`; iconițe material aproximate pentru HUD.
- Media3 ExoPlayer + HLS + UI (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui`) — suportă HLS, progressive și MPEG-TS HTTP.
- OkHttp, kotlinx.serialization-json, coroutines, Coil 3 (`coil-compose` + network OkHttp) pentru logo-uri.
- Teste: JUnit, coroutines-test, OkHttp MockWebServer.
- Versiunile exacte se aleg stabile în `libs.versions.toml` la implementare.

## 6. Persistență și securitate

- Cheie AES-GCM generată/ținută în Android Keystore (alias dedicat); criptăm cu ea JSON-ul pentru `SourceConfig`, `FormDraft` și cache-ul de canale, stocat în SharedPreferences privat / `filesDir/channels.enc` (criptare streaming pentru fișier, cu rescriere atomică tmp + rename). Nu se salvează în clar sursa, parolele, MAC-ul sau URL-urile de canale care pot conține credențe/tokenuri; redactarea Xtream cu tokenuri rămâne în plus ca apărare în adâncime. Favorites (doar ID-uri) pot rămâne în SharedPreferences simplu.
- Hidratare la pornire: citește sursa, canalele, favoritele și draftul. Dacă draftul există, se restaurează exact câmpurile și modul SRC (chiar dacă ultima încărcare a eșuat); dacă nu există draft, se precompletează din sursa activă (migrare pentru instalații existente). Draftul se salvează debounce (~300ms) după hidratare și imediat la apăsarea butonului de încărcare; nu se scrie niciodată un draft gol înainte de terminarea hidratării.
- La încărcare reușită: actualizează memoria și salvează sursa + canalele; la eroare: păstrează sursa/canalele anterioare, afișează eroarea, dar draftul cu MAC/portal rămâne salvat. „PURGE CACHE” șterge sursa activă + canalele, păstrează câmpurile din formular.
- Logging: tag `JARVIS` către logcat, URL mascat (`safeUrl`) și MAC mascat; niciodată parole, MAC complet sau tokenuri. Fără WebView, fără execuție de JavaScript, fără API-uri exportate.
- Permisiuni/manifest: fără permisiuni suplimentare în afară de INTERNET; `<queries>` pentru VLC, MX Player (ad/pro), Kodi, Just Player + intent VIEW http/https; `android.hardware.touchscreen required=false`, `android.software.leanback required=false`, `usesCleartextTraffic=true`.

## 7. Ecrane și comportament

**Temă**: fundal `#020608`, panouri `#08151D`/`#06121A`, borduri `#0E2A38`, accent `#16FFB2`, cyan `#19D6FF`, amber `#F5C742`, roșu `#FF4D6D`, text `#C9F7E7`, dim `#5A8B7F`, mono SpaceMono (copiem `frontend/assets/fonts/SpaceMono-Regular.ttf` în resurse; fallback monospace).

**Tabs (LIVE / VOD / SERIES / FAVS / SRC)**: bară de jos cu iconițe + etichete, tab selectat evidențiat; conținutul fiecărui tab păstrat la schimbare (fără remount inutil al listelor).

**ChannelList (LIVE/VOD/SERIES/FAVS)**:
- Header cu status dot, titlu (`JARVIS // LIVE FEED` etc.), contor, subtitlu sursă (`M3U_URL · ACTIVE CACHE`, etc.), căutare real-time, chips orizontale de grupuri.
- Carduri focusabile: index `001`, logo Coil sau iconiță TV, nume, grup, stea favorite; click/OK pornește player-ul; D-pad clar (focus ring/scale); căutare + filtru grup + favorite.
- Empty/loading/error states; mesaj clar pentru seriale fără episoade.

**SRC**:
- Panou „ACTIVE CACHE” cu eticheta sursei, statistici TOTAL/LIVE/VOD/SERIES și „PURGE CACHE”.
- Selector mod M3U / XTREAM / STALKER MAC; formularul modului ales cu câmpurile existente (M3U URL + MAC opțional; Xtream host/user/parolă; Stalker portal + MAC), validare format MAC `AA:BB:CC:DD:EE:FF`, butoane de încărcare cu spinner/disabled, toast + cutie de eroare.
- M3U local prin SAF (`ActivityResultContracts.OpenDocument`), citire text UTF-8 până la 25MB, parsare locală.
- Toate câmpurile și modul se restaurează din draft la restart.

**Player**:
- Top bar: back, nume canal, grup · tip, favorite.
- Video Media3 cu controale; overlay buffering/eroare; HUD ENGINE / KIND / URL mascat; butoane PLAY/PAUSE, RELOAD, VLC, ALTE PLAYERE.
- Rezolvare URL la intrare (direct sau Stalker), spinner, eroare cu REÎNCEARCĂ / ÎNAPOI; release player la ieșire; suport tastă play/pause telecomandă.
- Player extern: intent `ACTION_VIEW` către VLC direct, fallback chooser, fallback mesaj clar; `FLAG_ACTIVITY_NEW_TASK`; prinde `ActivityNotFoundException`.

## 8. Testare și acceptanță

**Unitare (rulează în CI)**: parser M3U (EXTINF fără virgulă, #EXTGRP, nume cu virgulă, detectare kind pe cuvinte întregi, ID stabil), normalizare MAC/portal, validare URL, redactare/restaurare Xtream, persistență sursă + draft (inclusiv draft păstrat la încărcare eșuată și ne-suprascriere înainte de hidratare), Stalker handshake/lista/canale/create_link cu retry la token expirat (MockWebServer), headere M3U cu MAC.

**Verificare pe dispozitiv (emulator/telefon, prin APK din CI)**:
- Builderul instalează APK-ul din artifact cu adb pe emulatorul/dispozitivul disponibil și rulează verificările de mai jos; testele Stalker/Xtream se marchează explicit „skip — sursă de test indisponibilă” dacă nu există portal/credențiale funcționale, fără să blocheze acceptanța celorlalte criterii.
1. Build CI verde (test + APK) și artifact descărcat.
2. Instalare curată; pornire fără pagină albă; comutare rapidă între taburi + Home/resume repetat nu lasă conținut gol.
3. Adăugare M3U URL (opțional MAC) și redare live; căutare/grup/favorite; player extern chooser/VLC.
4. `force-stop` + repornire: sursa activă, canalele, favoritele și câmpurile SRC (inclusiv MAC-ul tastat) sunt restaurate; un MAC tastat într-o încărcare Stalker eșuată rămâne în formular după restart.
5. Stalker (dacă portalul e disponibil) și Xtream (dacă există credențiale de test); eroare 503 afișată fără crash; fișier M3U local.
6. D-pad/focus pe TV și touch pe telefon; logcat fără FATAL/ANR; fără secrete în log.
7. Suricode scan după push; găsiri rezolvate/înregistrate.

**Cutover**: după acceptanță și confirmarea utilizatorului, se poate înlocui aplicația RN ca build principal; PR #1 rămâne necontopit până atunci. Ștergerea `frontend/`/`backend/` se face doar după decizia explicită a utilizatorului.

## 9. Ce rămâne de decis de builder

- Versiunile exacte compatibile AGP/Kotlin/Compose/Media3/Coil pentru SDK-ul disponibil în CI.
- Detalii de portare a protocoalelor și constantelor din sursele TS existente (sunt specificația de comportament).
- Așezarea exactă în layout a componentelor HUD, păstrând funcționalitatea și accesibilitatea focusului.
