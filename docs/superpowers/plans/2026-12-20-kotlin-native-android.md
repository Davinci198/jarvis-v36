# JARVIS IPTV nativ Android (Kotlin) — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Înlocuim frontend-ul Expo/React Native cu o aplicație Android nativă în Kotlin + Jetpack Compose (telefon + Android TV), cu aceleași funcții IPTV și persistență criptată fiabilă.

**Architecture:** Single-activity Compose; `JarvisViewModel` + `SourceRepository` dețin starea; taburile sunt randate condiționat în Compose, iar player-ul e o rută separată. Sursele M3U/Xtream/Stalker rulează direct pe dispozitiv prin OkHttp; sursa, draftul SRC și cache-ul de canale sunt criptate AES-GCM cu cheie Android Keystore și salvate în fișiere atomice.

**Tech Stack:** Kotlin, Jetpack Compose + Compose for TV, Navigation Compose, Media3 ExoPlayer + HLS, OkHttp, kotlinx.serialization, Coil 3, Android Keystore, JUnit + coroutines-test + MockWebServer.

**Spec:** `docs/superpowers/specs/2026-12-20-kotlin-native-android-design.md`

## Global Constraints

- Android only (fără iOS/web/backend); pachet `com.jarvis.iptv`, nume „JARVIS IPTV”.
- `minSdk 24`, `compileSdk 36`, `targetSdk 36`; `versionName "37.0.0"`, `versionCode 37`.
- `usesCleartextTraffic=true` pentru IPTV HTTP; doar scheme `http`/`https` pentru requesturi.
- Fără secrete în repo; release-ul CI e semnat cu keystore-ul de sideload din secrete GitHub Actions.
- Sursele, draftul SRC și cache-ul de canale nu se salvează în clar; logurile nu conțin parole, MAC complet, tokenuri sau URL-uri cu credențe.
- Taburile nu folosesc containere/fragmente native detașabile; comutarea taburilor și Home/resume nu trebuie să lase conținut gol.
- Draftul SRC se salvează și când încărcarea eșuează; nu se scrie un draft gol înainte de terminarea hidratării.
- Build-uri APK doar în CI; fără merge pe `main` fără confirmarea explicită a utilizatorului; orice push declanșează verificarea Suricode.
- Menținem `frontend/` și `backend/` neatinse până la decizia de ștergere; PR #1 rămâne necontopit.

## Review Focus

1. **Playlist mare / multe canale** — cache-ul nu are limita `CursorWindow` (ca AsyncStorage); 25MB M3U / mii de canale se salvează și se restaurează din fișier criptat atomic fără pierdere sau OOM; testat în `SourceStorageTest` / `SourceRepositoryTest` + acceptanță dispozitiv.
2. **Ordinea hidratare vs draft la pornire rece** — draftul salvat nu e suprascris cu câmpuri goale înainte de hidratare; sursa veche fără draft precompletează formularul; MAC/portal tastat la o încărcare eșuată rămâne după restart; testat în `JarvisViewModelTest`.
3. **Intrări malformate în parsere/protocoale** — EXTINF fără virgulă, virgule în ghilimele, #EXTGRP înainte/după EXTINF, ID-uri stabile/duplicate, MAC cu `-`, `mac=` în URL, portal cu `/c/`/`portal.php`/`server/load.php`, redactare/restaurare Xtream; testate în `M3uParserTest`, `StalkerClientTest`, `XtreamClientTest`, `SourceStorageTest`.
4. **Eșecuri de rețea și token expirat** — HTTP 429/453/503, timeout, răspuns >25MB, redirect, retry Stalker la `create_link`, păstrarea sursei anterioare la eroare și afișarea erorii fără crash; testate în `HttpFetcherTest`, `StalkerClientTest`, `JarvisViewModelTest`.
5. **TV remote / lifecycle / player** — Home/resume în timpul încărcării și comutări rapide de taburi nu lasă pagină albă; Back eliberează ExoPlayer; play/pause din telecomandă; VLC/chooser lipsă afișează mesaj; testat prin `PlayerUrlsTest` + verificarea pe dispozitiv din Task 11.

---

### Task 1: Schelet proiect Android + temă + CI cu semnare stabilă

**Files:**
- Create: `android-native/settings.gradle.kts`
- Create: `android-native/build.gradle.kts`
- Create: `android-native/gradle.properties`
- Create: `android-native/gradle/libs.versions.toml`
- Create: `android-native/gradlew`, `android-native/gradlew.bat`, `android-native/gradle/wrapper/gradle-wrapper.properties`, `android-native/gradle/wrapper/gradle-wrapper.jar`
- Create: `android-native/app/build.gradle.kts`
- Create: `android-native/app/src/main/AndroidManifest.xml`
- Create: `android-native/app/src/main/res/values/strings.xml`, `themes.xml`
- Create: `android-native/app/src/main/res/font/space_mono.ttf` (copiat din `frontend/assets/fonts/SpaceMono-Regular.ttf`)
- Create: `android-native/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png` (copiat din `frontend/assets/images/icon.png`), `android-native/app/src/main/res/drawable-nodpi/tv_banner.png` (copiat din `frontend/assets/images/tv_banner.png`)
- Create: `android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/theme/Theme.kt`
- Create: `.github/workflows/android-native.yml`
- Modify: `.github/workflows/android.yml` (doar trigger `workflow_dispatch` pe acest branch)
- Modify: `.gitignore` (ignoră `android-native/.gradle/`, `android-native/**/build/`, `android-native/local.properties`)

**Interfaces:**
- Produces: proiectul Gradle `android-native` care compilează și publică `jarvis-iptv-kotlin-apk`; `JarvisColors`/`JarvisTheme` în `ui/theme/Theme.kt`; workflow CI care rulează `./gradlew testDebugUnitTest assembleRelease`.

- [ ] **Step 1: Creează scheletul Gradle**

Versiuni inițiale în `libs.versions.toml`: AGP `8.13.2`, Kotlin + Compose plugin `2.3.21`, Gradle wrapper `8.14.3`, Compose BOM `2026.12.00`, tv-material `1.1.0`, activity-compose `1.13.1`, lifecycle-viewmodel-compose + lifecycle-runtime-compose `2.11.1`, navigation-compose `2.10.2`, media3 `1.11.1`, coil3 `3.7.0`, okhttp `5.5.1`, kotlinx-serialization-json `1.13.0`, coroutines `1.11.0`. Dacă CI respinge o versiune, ajustează doar numerele de versiune, păstrând API-urile din plan.

`app/build.gradle.kts`: namespace/applicationId `com.jarvis.iptv`, compileSdk 36, minSdk 24, targetSdk 36, versionCode 37, versionName `37.0.0`, `buildFeatures.compose = true`, Java/Kotlin target 17, signing release din env `JARVIS_KEYSTORE_PATH`/`JARVIS_KEYSTORE_PASSWORD`/`JARVIS_KEY_ALIAS`/`JARVIS_KEY_PASSWORD` cu fallback la `signingConfigs.getByName("debug")` doar pentru build local; în CI workflow-ul verifică secretele înainte.

- [ ] **Step 2: Configurează secretele de semnare o singură dată**

Rulează în Termux, în afara repo-ului:

```bash
keytool -genkeypair -v -keystore "$TMPDIR/jarvis-sideload.jks" -alias jarvis \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass jarvis-sideload -keypass jarvis-sideload \
  -dname "CN=JARVIS IPTV Sideload, O=JARVIS, C=RO"
base64 -w0 "$TMPDIR/jarvis-sideload.jks" > "$TMPDIR/jarvis-sideload.b64"
~/.local/bin/gh secret set ANDROID_KEYSTORE_BASE64 < "$TMPDIR/jarvis-sideload.b64"
printf '%s' 'jarvis-sideload' | ~/.local/bin/gh secret set ANDROID_KEYSTORE_PASSWORD
printf '%s' 'jarvis' | ~/.local/bin/gh secret set ANDROID_KEY_ALIAS
printf '%s' 'jarvis-sideload' | ~/.local/bin/gh secret set ANDROID_KEY_PASSWORD
rm -f "$TMPDIR/jarvis-sideload.jks" "$TMPDIR/jarvis-sideload.b64"
~/.local/bin/gh secret list | grep -E 'ANDROID_(KEYSTORE|KEY_)'
```

- [ ] **Step 3: Manifest + MainActivity + temă minimă**

`AndroidManifest.xml`: permisiune `INTERNET`; `<uses-feature android:name="android.hardware.touchscreen" android:required="false"/>`; `<uses-feature android:name="android.software.leanback" android:required="false"/>`; `<queries>` cu pachetele `org.videolan.vlc`, `com.mxtech.videoplayer.ad`, `com.mxtech.videoplayer.pro`, `org.xbmc.kodi`, `com.brouken.player` și intent VIEW pentru `http`/`https`; `<application android:usesCleartextTraffic="true" android:banner="@drawable/tv_banner" android:theme="@style/Theme.Jarvis">`; `MainActivity` exported cu LAUNCHER.

`MainActivity.kt` pornește `setContent { JarvisTheme { Surface(Modifier.fillMaxSize(), color = JarvisColors.bg) { Text("JARVIS // BOOT") } } }`. `themes.xml`: `parent="android:Theme.Material.NoActionBar"`, `android:windowBackground=#020608`, `android:windowLightStatusBar=false`.

- [ ] **Step 4: Workflow CI**

`.github/workflows/android-native.yml` pe push/PR: `actions/checkout@v4`, `actions/setup-java@v5` Temurin 21, `android-actions/setup-android@v3` cu `sdkmanager "platforms;android-36" "build-tools;36.0.0"`, `gradle/actions/setup-gradle@v4`, verifică secretele (`test -n "${{ secrets.ANDROID_KEYSTORE_BASE64 }}"`), decodează keystore-ul în `$RUNNER_TEMP/jarvis-sideload.jks`, apoi în `android-native/`: `chmod +x gradlew && ./gradlew testDebugUnitTest assembleRelease --no-daemon` cu env-urile de semnare; upload artifact `jarvis-iptv-kotlin-apk` din `android-native/app/build/outputs/apk/release/app-release.apk`. Pe acest branch, `.github/workflows/android.yml` are doar `workflow_dispatch`.

- [ ] **Step 5: Verifică build-ul în CI**

Push pe `feat/kotlin-native`; `gh run watch <run-id> --exit-status`; așteaptă `success`; descarcă artifactul și verifică `adb install` pe emulator sau `aapt dump badging` (`package: name='com.jarvis.iptv' versionCode='37' versionName='37.0.0'`).

- [ ] **Step 6: Commit**

```bash
git add android-native .github/workflows/android-native.yml .github/workflows/android.yml .gitignore
git commit -m "build(android): bootstrap native Kotlin Compose app and CI"
```

---

### Task 2: Modele + parser M3U

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/M3uParser.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/M3uParserTest.kt`

**Interfaces:**
- Produces (`Models.kt`):
  - `enum class ChannelKind { LIVE, VOD, SERIES }`
  - `@Serializable data class Channel(val id: String, val name: String, val url: String = "", val logo: String? = null, val group: String? = null, val tvgId: String? = null, val kind: ChannelKind, val streamId: String? = null, val seriesId: String? = null, val cmd: String? = null, val stalker: Boolean = false)`
  - `@Serializable sealed interface SourceConfig { val sourceId: String; @Serializable @SerialName("m3u_url") data class M3uUrl(val url: String, val mac: String? = null, override val sourceId: String) : SourceConfig; @Serializable @SerialName("m3u_file") data class M3uFile(val url: String = "local-file", override val sourceId: String) : SourceConfig; @Serializable @SerialName("xtream") data class Xtream(val host: String, val username: String, val password: String, override val sourceId: String) : SourceConfig; @Serializable @SerialName("stalker") data class Stalker(val portal: String, val mac: String, override val sourceId: String) : SourceConfig }`
  - `enum class SourceMode { M3U_URL, XTREAM, STALKER }`
  - `@Serializable data class FormDraft(val mode: SourceMode = SourceMode.M3U_URL, val m3uUrl: String = "", val m3uMac: String = "", val host: String = "", val username: String = "", val password: String = "", val portal: String = "", val mac: String = "")`
- Produces (`M3uParser.kt`): `object M3uParser { fun parse(content: String): List<Channel>; fun detectKind(group: String, url: String): ChannelKind }`

- [ ] **Step 1: Scrie testele care pică**

În `M3uParserTest.kt`:

```kotlin
@Test fun extinfWithoutCommaUsesTvgName() {
    val c = M3uParser.parse("#EXTINF:-1 tvg-id=\"x\" tvg-name=\"Fallback Name\" group-title=\"News\",\nhttp://e/1")
    assertEquals("Fallback Name", c.single().name)
    assertEquals("News", c.single().group)
    assertEquals(ChannelKind.LIVE, c.single().kind)
}

@Test fun nameWithCommaAndQuotesIsKept() {
    val c = M3uParser.parse("#EXTINF:-1 tvg-logo=\"http://l/a,b.png\",Channel, HD\nhttp://e/2")
    assertEquals("Channel, HD", c.single().name)
    assertEquals("http://l/a,b.png", c.single().logo)
}

@Test fun extgrpBeforeAndAfterExtinf() {
    val c = M3uParser.parse("#EXTGRP:Docs\n#EXTINF:-1,One\nhttp://e/1\n#EXTINF:-1,Two\n#EXTGRP:News\nhttp://e/2")
    assertEquals("Docs", c[0].group); assertEquals("News", c[1].group)
}

@Test fun detectKindUsesWholeWordsAndExtensions() {
    assertEquals(ChannelKind.LIVE, M3uParser.detectKind("Discovery", "http://e/live/1"))
    assertEquals(ChannelKind.VOD, M3uParser.detectKind("Movies", "http://e/1"))
    assertEquals(ChannelKind.SERIES, M3uParser.detectKind("TV Shows", "http://e/1"))
    assertEquals(ChannelKind.VOD, M3uParser.detectKind("", "http://e/movie.mp4?x=1"))
}

@Test fun idsAreStableAndDuplicatesGetSuffix() {
    val p = "#EXTINF:-1,Dup\nhttp://e/1\n#EXTINF:-1,Dup\nhttp://e/1"
    val a = M3uParser.parse(p); val b = M3uParser.parse(p)
    assertEquals(a.map { it.id }, b.map { it.id })
    assertNotEquals(a[0].id, a[1].id)
    assertTrue(a[1].id.endsWith("-1"))
}
```

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*M3uParserTest'`
Expected: FAIL (clasele nu există).

- [ ] **Step 3: Implementează modelele și parserul**

Portează fidel `frontend/src/utils/m3u.ts`: split EXTINF cu ghilimele, atribute `key="value"`, `#EXTGRP`, fallback `tvg-name`/`Unknown`, detectKind pe cuvinte întregi + extensii VOD, hash FNV-1a 32-bit dual în 16 caractere hex și sufix `-count` pentru duplicate. Normalizează `\uFEFF` și CRLF.

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*M3uParserTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt \
  android-native/app/src/main/java/com/jarvis/iptv/data/remote/M3uParser.kt \
  android-native/app/src/test/java/com/jarvis/iptv/data/remote/M3uParserTest.kt
git commit -m "feat(kotlin): add domain models and M3U parser"
```

---

### Task 3: HTTP + clienți M3U URL și Xtream

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/HttpFetcher.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/UrlSafety.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/XtreamUrls.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/M3uClient.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/XtreamClient.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/HttpAndXtreamTest.kt`

**Interfaces:**
- Produces (`UrlSafety.kt`): `object UrlSafety { fun maskUrl(url: String): String; fun maskMac(mac: String?): String; fun isHttpUrl(url: String): Boolean }`; `object MacUtils { fun normalize(mac: String): String; fun detectFromUrl(url: String): String? }` (`normalize` acceptă `:`/`-`, întoarce uppercase cu `:`, aruncă `IllegalArgumentException("MAC invalid (format AA:BB:CC:DD:EE:FF)")`)
- Produces (`HttpFetcher.kt`): `data class TextResponse(val status: Int, val ok: Boolean, val body: String)`; `class HttpFetcher(private val client: OkHttpClient = defaultClient()) { suspend fun getText(url: String, headers: Map<String, String> = emptyMap(), maxBytes: Int = 25 * 1024 * 1024, retries: Int = 3): TextResponse; fun buildMagHeaders(url: String, mac: String): Map<String, String> }`; retry doar pe `429, 502, 503, 504` cu backoff maxim 5s; respinge schemele non-http(s), limitează corpul la `maxBytes` și timeout citire 90s.
- Produces (`M3uClient.kt`): `interface M3uRemote { suspend fun fetch(url: String, mac: String?): String }`; `class M3uClient(private val http: HttpFetcher) : M3uRemote` — normalizează/detectează MAC-ul din URL, trimite headerele MAG când există, verifică `#EXTINF:` și aruncă mesajele românești existente (`Playlist-ul a răspuns HTTP ...`, `URL-ul a returnat o pagină HTML...`).
- Produces (`XtreamClient.kt`): `data class XtreamLoadResult(val channels: List<Channel>, val warnings: List<String>)`; `interface XtreamRemote { suspend fun load(host: String, username: String, password: String, onProgress: (String, String?) -> Unit = { _, _ -> }): XtreamLoadResult }`; `class XtreamClient(private val http: HttpFetcher) : XtreamRemote`
- Produces (`XtreamUrls.kt`): `object XtreamUrls { const val USER_TOKEN; const val PASS_TOKEN; fun redact(source: SourceConfig?, channels: List<Channel>): List<Channel>; fun restore(source: SourceConfig?, channels: List<Channel>): List<Channel> }`

- [ ] **Step 1: Scrie testele care pică (MockWebServer)**

`HttpAndXtreamTest.kt`:
- `retries503ThenSucceeds`: enqueue 503, apoi 200 body `#EXTINF:-1,X\nhttp://e/1`; `M3uClient(fetcher).fetch(url, null)` returnează textul; `server.requestCount == 2`.
- `addsMagHeadersOnlyWhenMacPresent`: cheamă `fetch("http://host/get.php", "00-1a-79-aa-bb-cc")`; verifică al doilea request are `Cookie` începând cu `mac=00:1A:79:AA:BB:CC`, `Referer` `.../c/`, `User-Agent` STALKER_UA.
- `rejectsOversizeAndFileScheme`: server trimite corp peste `maxBytes=128` → excepție; `getText("file:///etc/passwd")` → excepție fără request.
- `xtreamLoadsLiveVodSeries`: MockWebServer răspunde la `player_api.php?username=u&password=p` cu `{user_info:{auth:1,status:"Active"}, server_info:{url:"cdn.test",port:"8080",https_port:"443"}}` și la acțiunile `get_live_streams/get_live_categories/get_vod_streams/get_vod_categories/get_series/get_series_categories` cu câte un element; verifică 3 canale, URL live `/live/u/p/101.m3u8` (extensie default `m3u8` dacă lipsește), grup mapat, ID stabil.
- `redactAndRestoreXtreamCredentials`: după `redact`, URL-ul conține `__JARVIS_XTREAM_USER__` și `__JARVIS_XTREAM_PASS__`, nu conține `u`/`p`; după `restore` revine la URL-ul inițial; canalele non-Xtream rămân identice.
- `maskUrlHidesCredentialsAndQuery`: `maskUrl("http://u:p@h:8080/live/u/p/1.ts?token=x")` nu conține `u:p`, `u/p` sau `token=x`.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*HttpAndXtreamTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează**

Portează logica din `frontend/src/utils/http.ts`, `xtream.ts` și `log.ts` (`safeUrl`), păstrând parametrii Xtream (`player_api.php`, acțiunile live/vod/series + categorii, formatarea URL-urilor cu extensie `m3u8/mp4/mkv`). `HttpFetcher` folosește OkHttp cu redirect-uri, timeout connect 15s/read 90s, citează corpul cu limită de bytes, respectă `Retry-After` dar cap la 5s.

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*HttpAndXtreamTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/remote \
  android-native/app/src/test/java/com/jarvis/iptv/data/remote/HttpAndXtreamTest.kt
git commit -m "feat(kotlin): add OkHttp fetcher, M3U client and Xtream client"
```

---

### Task 4: Client Stalker MAC (handshake, liste, create_link)

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/StalkerClient.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/StalkerClientTest.kt`

**Interfaces:**
- Produces:
  - `data class StalkerPortal(val root: String, val apiUrl: String, val referer: String, val host: String)`
  - `data class StalkerLoadResult(val portal: String, val mac: String, val channels: List<Channel>, val warnings: List<String>)`
  - `class StalkerException(message: String) : Exception(message)`
  - `object StalkerUtils { fun normalizeMac(mac: String): String; fun detectMacFromUrl(url: String): String?; fun normalizePortal(raw: String): StalkerPortal; fun deviceIds(mac: String): Triple<String, String, String> }`
  - `interface StalkerRemote { suspend fun load(portalRaw: String, macRaw: String, onProgress: (String, String?) -> Unit = { _, _ -> }): StalkerLoadResult; suspend fun resolveLink(portalRaw: String, macRaw: String, kind: ChannelKind, cmd: String): String }`
  - `class StalkerClient(private val http: HttpFetcher) : StalkerRemote`

- [ ] **Step 1: Scrie testele care pică**

`StalkerClientTest.kt`:
- `normalizeMacAndDetectFromUrl`: aceleași cazuri ca `backend/tests/test_stalker.py::test_normalize_mac`; `detectMacFromUrl("http://h/get.php?mac=00-1a-79-aa-bb-cc") == "00:1A:79:AA:BB:CC"`.
- `normalizePortalStripsKnownSuffixes`: toate perechile din `test_stalker.py::test_normalize_portal` (inclusiv `portal.test:8080`, `/c/`, `/c/portal.php`, `/server/load.php`, `/stalker_portal/c/`); `normalizePortal("ftp://x")` și string gol aruncă `StalkerException`.
- `loadMapsChannelsAndSendsAuth`: MockWebServer care primește `type=stb&action=handshake` → `{"js":{"token":"TOKEN123"}}`, `get_profile` → profil cu `id`, `status:"Active"`, `blocked:"0"` și verifică `Authorization: Bearer TOKEN123` + `Cookie mac=...`; apoi răspunsuri pentru `get_live_channels` (2 canale) și `get_vod_list`/`get_series`; verifică `sourceId`/nume/grup/logo/cmd/kind și că live are `url=""`, `cmd` setat; `warnings` gol.
- `rejectsBlockedOrEmptyProfile`: profil `{}` sau `blocked:"1"` → `StalkerException`.
- `resolveLinkStripsFfmpegPrefixAndRetriesOnce`: primul `create_link` răspunde eroare/JSON fără `cmd`, al doilea succes cu `{"js":{"cmd":"ffmpeg http://cdn.test/live/101.m3u8"}}`; rezultatul e URL curat; numărul de handshake-uri = 2; `kind` invalid sau `cmd` gol → `StalkerException`.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*StalkerClientTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează**

Portează fidel `frontend/src/utils/stalker.ts` și cazurile din `backend/stalker.py`/`backend/tests/test_stalker.py`: hash MD5/SHA-256 pentru `deviceIds` (poți folosi `java.security.MessageDigest` în locul implementării manuale, păstrând aceleași intrări ASCII), headerele MAG, handshake → get_profile → pagini live/vod/series (max 50 pagini), mapare categorii, `create_link` cu `stype` `itv`/`vod`/`series`, cache token în memorie cu TTL 10 minute și retry o dată la token expirat, curățare prefix `ffmpeg|ffrtNN|auto`. ID-uri: `stalker-<kind>-<id>`.

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*StalkerClientTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/remote/StalkerClient.kt \
  android-native/app/src/test/java/com/jarvis/iptv/data/remote/StalkerClientTest.kt
git commit -m "feat(kotlin): add on-device Stalker MAC client"
```

---

### Task 5: Criptare Keystore + storage criptat atomic

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/SecretStore.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/SourceStorage.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/EncryptedSourceStorage.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt`

**Interfaces:**
- Produces (`SecretStore.kt`):
  - `interface Crypto { fun encrypt(plain: ByteArray): ByteArray; fun decrypt(cipher: ByteArray): ByteArray }`
  - `interface KeyValueStore { fun get(key: String): String?; fun put(key: String, value: String); fun remove(key: String) }`
  - `class KeystoreCrypto : Crypto` (AES/GCM/NoPadding, cheie `jarvis_storage_key` în AndroidKeyStore)
  - `class SharedPrefsKeyValueStore(context: Context) : KeyValueStore`
- Produces (`SourceStorage.kt`):
  - `data class PersistedData(val source: SourceConfig?, val channels: List<Channel>, val favorites: Set<String>, val draft: FormDraft?)`
  - `interface SourceStorage { suspend fun loadAll(): PersistedData; suspend fun saveDraft(draft: FormDraft); suspend fun saveSource(source: SourceConfig?); suspend fun saveChannels(source: SourceConfig?, channels: List<Channel>); suspend fun saveFavorites(ids: Set<String>); suspend fun clearSourceAndChannels() }`
- Produces (`EncryptedSourceStorage.kt`): `class EncryptedSourceStorage(private val crypto: Crypto, private val prefs: KeyValueStore, private val filesDir: File, private val io: CoroutineDispatcher = Dispatchers.IO) : SourceStorage`; fișier canale `filesDir/channels.enc` scris în `channels.enc.tmp` apoi `renameTo`; JSON via `kotlinx.serialization`; chei prefs `jarvis.source.v3`, `jarvis.draft.v1`, `jarvis.favorites.v1`.

- [ ] **Step 1: Scrie testele care pică**

`EncryptedSourceStorageTest.kt` cu `FakeCrypto` (inversează biții/XOR) și `MapKeyValueStore`, `TemporaryFolder`:
- `roundTripsEncryptedSourceDraftChannelsFavorites`: salvează source Stalker, draft cu MAC, 5000 canale, favorites; reîncarcă și compară egal; fișierul/prefs nu conțin `00:1A:79`, portalul sau numele primului canal în clar.
- `xtreamCredentialsAreRedactedBeforeEncryption`: salvează source Xtream + canal URL `http://h/live/u/p/1.m3u8`; `loadAll()` întoarce canalul cu `u/p` restaurat în memorie; inspectând bytes decriptați ai fișierului, URL-ul conține tokenurile și nu conține `u/p` (testează `XtreamUrls` cu storage prin decriptare FakeCrypto).
- `corruptDataReturnsEmptyInsteadOfCrashing`: scrie bytes aleator în `channels.enc` și valoare invalidă în prefs; `loadAll()` întoarce sursă null/canale goale, fără excepție.
- `clearSourceKeepsDraftAndFavorites`: după clear, source null, channels goale, draft și favorites rămase.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*EncryptedSourceStorageTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează**

`KeystoreCrypto` creează cheia AES 256 GCM dacă lipsește (`KeyGenParameterSpec` cu `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`), prefixează IV-ul de 12 bytes la ciphertext. `EncryptedSourceStorage` codează JSON UTF-8, criptează, base64 pentru prefs; pentru canale scrie bytes criptați direct în fișier; la citire orice eroare de decriptare/parsare este prinsă și întoarce valori goale + log `JARVIS` fără date sensibile. Aplică `XtreamUrls.redact` la salvare și `XtreamUrls.restore` la citire. `loadAll()` citește sursa, draftul, favoritele și canalele.

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*EncryptedSourceStorageTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/storage \
  android-native/app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt
git commit -m "feat(kotlin): add encrypted atomic source/channel storage"
```

---

### Task 6: SourceRepository ( orchestrare surse, favorite, player resolution)

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `data class SourceState(val source: SourceConfig? = null, val channels: List<Channel> = emptyList(), val favorites: Set<String> = emptySet(), val loading: Boolean = false, val error: String? = null, val hydrated: Boolean = false)`
  - `class SourceRepository(private val storage: SourceStorage, private val m3u: M3uRemote, private val xtream: XtreamRemote, private val stalker: StalkerRemote)`
  - `val state: StateFlow<SourceState>`
  - `suspend fun hydrate()`
  - `suspend fun loadStoredDraft(): FormDraft?`, `suspend fun saveDraft(draft: FormDraft)`
  - `suspend fun loadM3uUrl(url: String, mac: String?): Result<Unit>`, `suspend fun loadM3uRaw(content: String): Result<Unit>`, `suspend fun loadXtream(host: String, username: String, password: String): Result<Unit>`, `suspend fun loadStalker(portal: String, mac: String): Result<Unit>`
  - `suspend fun resolveStream(channel: Channel): String`
  - `suspend fun clearSource()`
  - `fun toggleFavorite(id: String)`, `fun isFavorite(id: String): Boolean`

- [ ] **Step 1: Scrie testele care pică**

`SourceRepositoryTest.kt` cu fake storage/clients și `runTest`:
- `hydrateLoadsStoredStateAndRestoresXtream`: storage cu sursă+canale+2 favorite → `hydrate()` duce `hydrated=true`, source, channels restaurate, favorites păstrate.
- `loadM3uUrlSuccessPersistsAndClearsError`: fake M3U client întoarce 2 canale → sursă `M3uUrl` cu MAC normalizat, canale setate, `saveSource`+`saveChannels` apelate, `loading=false`, `error=null`.
- `loadM3uUrlFailureKeepsPreviousSource`: după o încărcare reușită, client aruncă `Playlist-ul a răspuns HTTP 454` → `Result.failure`, sursa/canalele anterioare neschimbate, `error` setat, `loading=false`.
- `loadStalkerFailureKeepsPreviousSourceAndMessage`: verifică mesajul din excepție în `state.error`.
- `clearSourceRemovesOnlySourceAndChannels`: păstrează favorites; apel storage clear.
- `resolveStreamHandlesDirectStalkerAndMissing`: canal cu URL → URL direct; canal `stalkerCmd` → apelează `stalker.resolveLink(portal, mac, kind, cmd)`; canal fără URL și fără cmd → mesaj „Canalul nu are un stream valid.”; serie fără link → mesaj despre episoade.
- `toggleFavoritePersists`: adaugă/scoate ID și salvează lista.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*SourceRepositoryTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează**

Repository e singurul loc care modifică `SourceState`; fiecare `load*` setează `loading=true`, `error=null`, apelează clientul, creează `sourceId` local (`local-m3u-...`, `local-file-...`, `xtream-...`, `stalker-...`), salvează canalele apoi sursa, și în catch păstrează starea anterioară + setează `error = e.message`; întoarce `Result`. `resolveStream` folosește `source` curent pentru Stalker. `toggleFavorite` e sincron și pornește persistarea în scope-ul repository-ului (constructor primește `CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)`).

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*SourceRepositoryTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/repository \
  android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt
git commit -m "feat(kotlin): orchestrate sources, favorites and stream resolution"
```

---

### Task 7: JarvisViewModel + draft SRC (restaurare și salvare la eșec)

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisUiState.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/JarvisApplication.kt` (AppContainer: storage, repo, clients)
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- Produces (`JarvisUiState.kt`): `data class DraftState(val mode: SourceMode = SourceMode.M3U_URL, val m3uUrl: String = "", val m3uMac: String = "", val host: String = "", val username: String = "", val password: String = "", val portal: String = "", val mac: String = "", val formReady: Boolean = false, val toast: String? = null)`; `data class JarvisUiState(val source: SourceState = SourceState(), val draft: DraftState = DraftState())`
- Produces (`JarvisViewModel.kt`): `class JarvisViewModel(private val repo: SourceRepository) : ViewModel()` cu `val ui: StateFlow<JarvisUiState>`, `fun onModeChange(mode)`, `fun onM3uUrlChange(v)`, `fun onM3uMacChange(v)`, `fun onHostChange(v)`, `fun onUsernameChange(v)`, `fun onPasswordChange(v)`, `fun onPortalChange(v)`, `fun onMacChange(v)`, `fun submit()`, `fun loadM3uFile(content: String)`, `fun clearSource()`, `fun toggleFavorite(id: String)`, `fun consumeToast()`, `suspend fun resolveStream(channel: Channel): String`. Init apelează `repo.hydrate()`, apoi restaurează draftul.

- [ ] **Step 1: Scrie testele care pică**

`JarvisViewModelTest.kt` cu `MainDispatcherRule` și fake-uri:
- `restoresSavedDraftOverActiveSource`: storage are sursă M3U + draft STALKER cu portal+MAC; după init + advanceUntilIdle, `draft.mode==STALKER`, portalul și MAC-ul sunt exact cele din draft, `formReady=true`.
- `prefillsFormFromActiveSourceWhenNoDraft`: fără draft, sursă `M3uUrl(url, mac)` → câmpurile `m3uUrl`/`m3uMac` precompletate, mod M3U.
- `doesNotPersistBlankDraftBeforeHydration`: storage cu citire întârziată (fake suspend); înainte de eliberarea citirii, `saveDraft` nu e apelat; după hidratare, draftul salvat conține valorile restaurate.
- `debouncesAndPersistsDraftEdits`: `onMacChange("00:1A:79:AA:BB:CC")`, advance 299ms → fără save; advance 1ms → save cu MAC-ul.
- `failedStalkerSubmitStillSavesDraft`: draft STALKER cu portal+MAC, client Stalker aruncă `HTTP 503`; `submit()` salvează imediat draftul (înainte de rezultat), `source.error` conține mesajul, câmpurile rămân intacte.
- `successfulSubmitUpdatesSourceAndToast`: submit M3U reușit → toast „Playlist loaded”, sursa activă actualizată.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*JarvisViewModelTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează**

`JarvisViewModel` combină `repo.state` cu `draft` intern. La init: `repo.hydrate()`, apoi citește `repo.loadStoredDraft()`; dacă există draft → aplică exact câmpurile/mode; altfel dacă `repo.state.value.source` există → precompletează câmpurile modului sursei (`M3uUrl` → URL+MAC, `Xtream` → host/user/par, `Stalker` → portal+MAC); setează `formReady=true`. Fiecare editare a unui câmp pornește un job de debounce 300ms care apelează `repo.saveDraft(...)`; `submit()` apelează `repo.saveDraft(current)` imediat, apoi lansează `repo.load*` după mod cu validările existente (URL ne-gol, toate câmpurile Xtream, portal+MAC valid `^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$`), afișează toast la succes sau eroarea în `toast`/`source.error`. `loadM3uFile` apelează `repo.loadM3uRaw`. Nu loga valori sensibile; folosește `Log.i("JARVIS", "SOURCES ...")` doar cu URL mascat și MAC mascat.

- [ ] **Step 4: Rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*JarvisViewModelTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt \
  android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisUiState.kt \
  android-native/app/src/main/java/com/jarvis/iptv/JarvisApplication.kt \
  android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt
git commit -m "feat(kotlin): add app ViewModel with persisted SRC draft"
```

---

### Task 8: Shell Compose, taburi, listă canale și filtre

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt` (NavHost `tabs`/`player`, bottom bar, `Scaffold`)
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/components/Focusable.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/channels/ChannelFilters.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/channels/ChannelListScreen.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt` (creează `JarvisViewModel` și cheamă `JarvisApp`)
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/channels/ChannelFiltersTest.kt`

**Interfaces:**
- Produces (`ChannelFilters.kt`): `object ChannelFilters { fun forTab(channels: List<Channel>, kind: ChannelKind, favorites: Set<String>): List<Channel>; fun groups(channels: List<Channel>): List<String>; fun filter(channels: List<Channel>, search: String, group: String): List<Channel> }`
- Produces (`Focusable.kt`): `@Composable fun FocusableCard(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit)` cu border/focus scale vizibil la D-pad; `@Composable fun FocusableButton(...)`.
- Produces (`JarvisApp.kt`): `@Composable fun JarvisApp(viewModel: JarvisViewModel)`; taburi `LIVE`, `VOD`, `SERIES`, `FAVS`, `SRC` cu iconițe + etichete; conținutul tabului activ e randat direct în Compose (fără containere native detașabile).

- [ ] **Step 1: Scrie testele pentru filtre**

`ChannelFiltersTest.kt`:
- `favoritesTabShowsOnlyFavoritedLiveVodSeries` — 3 canale, unul favorit live, unul favorit vod; verifică kind-ul filtrat corect.
- `filterIsCaseInsensitiveAndAppliesGroup` — „pro” găsește „ProTV HD” și „PRO Cinema”, grupul „News” restrânge.
- `groupsReturnsAllFirstThenSortedUnique` — input cu grupuri duplicate/null; rezultat `["ALL", ...]` sortat.

- [ ] **Step 2: Rulează testele și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*ChannelFiltersTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează shell-ul și ecranul de listă**

Temă HUD cu valorile din spec (`#020608`, `#08151D`, `#16FFB2` etc.) și SpaceMono din resurse. `JarvisApp` colectează `ui` cu `collectAsStateWithLifecycle()` din `lifecycle-runtime-compose`, păstrează tabul selectat cu `rememberSaveable`, iar fiecare tab montează `ChannelListScreen` (pentru SRC montează un placeholder „JARVIS // SOURCES” până în Task 9). `ChannelListScreen`: header cu status dot/titlu (`JARVIS // LIVE FEED`, etc.)/contor/subtitlu sursă, `TextField` căutare, rând orizontal de chips-uri grupuri, `LazyColumn` cu carduri focusabile (index 3 cifre, logo Coil sau iconiță TV, nume, grup, stea favorite), empty/loading/error states. Click pe card: `viewModel.playChannel(channel)` + navighează la `player` (adaugă `activeChannel: Channel?` în `JarvisUiState` și `fun playChannel(channel: Channel)` în ViewModel).

- [ ] **Step 4: Compilează și rulează testele**

Run: `cd android-native && ./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL; `ChannelFiltersTest` PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/ui android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt \
  android-native/app/src/test/java/com/jarvis/iptv/ui/channels/ChannelFiltersTest.kt
git commit -m "feat(kotlin): add Compose shell, tabs and channel list"
```

---

### Task 9: Ecranul SRC (formulare surse + fișier M3U local)

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/sources/SourcesScreen.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt` (leagă tabul SRC)
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/sources/FilePicker.kt` (citire UTF-8 cu limită 25MB din `Uri`)

**Interfaces:**
- Consumes: `JarvisViewModel.ui`, `JarvisViewModel.on*Change`, `submit()`, `loadM3uFile()`, `clearSource()`, `consumeToast()`.
- Produces: `@Composable fun SourcesScreen(ui: JarvisUiState, viewModel: JarvisViewModel)` și `suspend fun readM3uUri(context: Context, uri: Uri): String` (limită 25MB, aruncă mesaj clar dacă depășește).

- [ ] **Step 1: Implementează ecranul SRC**

Layout în `LazyColumn`/`ScrollView` Compose: panou „ACTIVE CACHE” cu eticheta sursei (`M3U`, `M3U + MAC`, `M3U · LOCAL FILE`, `XTREAM · user@host`, `STALKER · mac @ portal`), statistici TOTAL/LIVE/VOD/SERIES, buton „PURGE CACHE” (`clearSource`); rând de moduri M3U/XTREAM/STALKER MAC; formularul modului cu câmpurile legate de `ui.draft`, validare MAC, buton de încărcare cu spinner când `ui.source.loading`, cutie eroare `ui.source.error`, toast. În modul M3U adaugă buton „SELECT LOCAL .M3U FILE” cu `rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument())` care citește textul cu `readM3uUri` și cheamă `viewModel.loadM3uFile(text)`; prinde erorile și le afișează ca toast. Folosește `FocusableButton`/`FocusableCard` peste tot pentru D-pad; câmpurile TextInput rămân editabile pe telefon.

- [ ] **Step 2: Compilează și rulează testele existente**

Run: `cd android-native && ./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL, toate testele PASS.

- [ ] **Step 3: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/ui/sources \
  android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt
git commit -m "feat(kotlin): add SRC screen with persisted source forms"
```

---

### Task 10: Player Media3 + player extern + telecomandă TV

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/player/PlayerUrls.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/player/ExternalPlayer.kt`
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/player/PlayerScreen.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt` (rută `player` cu `activeChannel`, back)
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/player/PlayerUrlsTest.kt`

**Interfaces:**
- Produces (`PlayerUrls.kt`): `object PlayerUrls { fun maskStreamUrl(url: String): String }`
- Produces (`ExternalPlayer.kt`): `object ExternalPlayer { fun openInVlc(context: Context, url: String): Boolean; fun openChooser(context: Context, url: String): Boolean }` — încearcă `Intent(ACTION_VIEW, Uri.parse(url)).setPackage("org.videolan.vlc")` apoi chooser; prinde `ActivityNotFoundException`/`SecurityException`; adaugă `FLAG_ACTIVITY_NEW_TASK`.
- Produces (`PlayerScreen.kt`): `@Composable fun PlayerScreen(viewModel: JarvisViewModel, channel: Channel, onBack: () -> Unit)`.

- [ ] **Step 1: Scrie testul pentru mascarea URL-ului**

`PlayerUrlsTest.kt`: `maskStreamUrl("http://h:8080/live/user/pass/101.m3u8?token=abc")` conține `••••` și nu conține `user`, `pass` sau `token=abc`; `maskStreamUrl("http://u:p@h/stream.ts?x=1")` nu conține `u:p`; URL simplu rămâne lizibil.

- [ ] **Step 2: Rulează testul și verifică eșecul**

Run: `cd android-native && ./gradlew testDebugUnitTest --tests '*PlayerUrlsTest'`
Expected: FAIL.

- [ ] **Step 3: Implementează player-ul**

`PlayerScreen`: la intrare rezolvă URL-ul cu `viewModel.resolveStream(channel)` (spinner „RESOLVING STREAM...”, eroare cu „REÎNCEARCĂ”/„ÎNAPOI”); creează `ExoPlayer.Builder(context).build()` cu `MediaItem.fromUri(streamUrl)`, `setMediaSource` HLS/progressive default Media3 (include `media3-exoplayer-hls`), `playWhenReady=true`; afișează `PlayerView` în `AndroidView` cu `contentScale = AspectRatioFrameLayout.RESIZE_MODE_FIT`; top bar back + nume + grup·tip + favorite; HUD ENGINE/KIND/URL mascat; butoane focusabile PLAY/PAUSE, RELOAD (`player.seekTo(0); player.prepare(); player.play()`), VLC, ALTE PLAYERE cu mesaj clar când nu există player; listener pentru eroare și buffering; `DisposableEffect` eliberează player-ul; `onPreviewKeyEvent`/`onKeyEvent` pentru `KEYCODE_MEDIA_PLAY_PAUSE` și `KEYCODE_DPAD_CENTER` pe butoane; `BackHandler` apelează `onBack`. Dacă `channel` e serie fără sursă, afișează mesajul de eroare din resolve. În `JarvisApp`, ruta `player` folosește `activeChannel`; dacă lipsește, arată fallback cu RETURN.

- [ ] **Step 4: Rulează testele + build**

Run: `cd android-native && ./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL, `PlayerUrlsTest` PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/ui/player \
  android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt \
  android-native/app/src/test/java/com/jarvis/iptv/ui/player/PlayerUrlsTest.kt
git commit -m "feat(kotlin): add Media3 player, external players and TV controls"
```

---

### Task 11: Finisare, CI complet, acceptanță pe dispozitiv și documentație

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt` / `JarvisApplication.kt` (instanțiere completă AppContainer, edge-to-edge dacă e nevoie)
- Modify: `README.md` (secțiune scurtă „Android Kotlin build” cu artifactul CI și cerințele de semnare; păstrează istoricul RN)
- Modify: `shuricode-findings.md` dacă apar găsiri noi
- Test: verificare CI + dispozitiv

**Interfaces:**
- Consumes: toate componentele Tasks 1–10.

- [ ] **Step 1: Leagă aplicația completă și verifică local compilarea**

`MainActivity` creează `JarvisApplication` container (din `applicationContext`), `JarvisViewModel` și cheamă `JarvisApp`; verifică `./gradlew testDebugUnitTest assembleRelease` în CI (local nu se build-uiește APK-ul pe Termux conform regulii).

- [ ] **Step 2: Push și CI**

`git push -u origin feat/kotlin-native`; pornește `gh run watch <run-id> --exit-status`; verifică joburile verzi și descarcă artifactul `jarvis-iptv-kotlin-apk` în `~/9remote-uploads/opencode/apk-kotlin/`. Rulează scanarea Suricode după push; rezolvă și notează orice găsire nouă.

- [ ] **Step 3: Instalare și acceptanță pe emulator/dispozitiv**

Cu `adb -s emulator-5554`: dezinstalează vechea aplicație RN dacă semnătura diferă (`adb uninstall com.jarvis.iptv`), instalează APK-ul Kotlin (`adb install`), apoi verifică:
- La următorul build CI, `adb install -r` peste instalarea existentă trebuie să reușească și să păstreze sursele/draftul (confirmă semnarea stabilă).
1. Pornire curată fără pagină albă; comută rapid LIVE→SRC→FAVS→LIVE de 10 ori și fă Home/resume de 5 ori (inclusiv în timpul unei încărcări) — conținutul rămâne vizibil.
2. Adaugă M3U URL (cu MAC opțional dacă e cazul) și redă un canal live; verifică search, grup, favorite, player, VLC/chooser.
3. `adb shell am force-stop com.jarvis.iptv` și repornește: sursa, canalele, favoritele și câmpurile SRC (inclusiv MAC-ul tastat) sunt restaurate.
4. Introdu portal+MAC Stalker și apasă SYNC; dacă portalul eșuează (ex. 503/ timeout), forțează oprirea și repornește: portalul și MAC-ul rămân în formular. Dacă portalul funcționează, verifică încărcarea canalelor și redarea unui link rezolvat.
5. Verifică logcat `adb logcat -d -s JARVIS` fără parole/MAC complet/URL cu credențe; fără FATAL/ANR.
6. Dacă există surse Xtream de test, încarcă-le; altfel notează explicit „skip Xtream — credențiale indisponibile”.

- [ ] **Step 4: Curăță procesele adb și commit final**

Nu lăsa watchers/forwarduri adb în fundal; nu opri fork-serverul existent. Actualizează `README.md` cu rezultatul verificării și pașii de build; commit:

```bash
git add README.md android-native
git commit -m "docs: document native Kotlin Android build and verification"
```

- [ ] **Step 5: Raportează utilizatorului**

Trimite rezultatul CI + verificărilor, menționează explicit că PR #1 rămâne necontopit și cere confirmarea înainte de orice merge pe `main` sau ștergere a `frontend/`/`backend/`.
