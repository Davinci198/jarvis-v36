# Design: Provideri activi multipli, manager liste, grupuri unificate, canale ascunse, subtitrări românești și Dolby

Data: 2026-12-26
Status: propus spre aprobare (după brainstorming cu utilizatorul)

## 1. Intent și de ce

Utilizatorul folosește Jarvis IPTV zilnic pe TV box (Xiaomi TV Box S 2nd Gen, MiTV-AFKR0 / `jaws`, Android 14) și pe telefon. Vrea un pachet de îmbunătățiri pentru folosirea zilnică, în ordinea:

1. Manager de liste mai complet: mai mulți provideri activi simultan (separați, nu contopiți), buton **Modifică** între Activează și Șterge pentru redenumire și actualizare listă.
2. Selectorul de grupuri din meniul principal să includă și categoriile de filme și seriale; **Administrează** primul în listă; navigarea D-pad pe dreapta și butonul **Gata** să funcționeze.
3. Pe canal: ținere lungă → meniu cu **Favorit** și **Ascunde canalul**, plus posibilitatea de reactivare.
4. Subtitrare globală în limba română la filme/seriale/live, cu sursă gratuită, inspirată funcțional de aplicația de referință (fără nicio referință la ea în cod/stringuri/loguri).
5. Suport Dolby audio/video pe baza codecurilor reale ale TV box-ului.

## 2. Goals

- **G1 – Provideri și manager:**
  - Mai mulți provideri (liste salvate) pot fi activi simultan; fiecare listă salvată rămâne separată (fără contopirea canalelor).
  - În meniul principal apare un selector de provider (pastile/taburi) când există ≥2 provideri activi; comutarea schimbă providerul curent fără a dezactiva ceilalți.
  - Rândul extins al listei are trei butoane: **Activează / Dezactivează**, **Modifică** (la mijloc), **Șterge**.
  - **Modifică** deschide un dialog cu numele actualizabil și acțiunea de actualizare (re-descărcare) a listei din sursa ei salvată.
- **G2 – Grupuri:**
  - Dialogul de selectare a grupului are sus taburi **Live | Filme | Seriale**; selecția unei categorii din alt tip navighează în ecranul potrivit cu grupul ales.
  - **Administrează** este primul element din listă în modul selectare.
  - Butonul din header (**Administrează** / **Gata**) este focusabil cu D-pad dreapta și clickabil; **Gata** funcționează și iese din modul administrare.
  - Selecțiile de grup și grupurile ascunse sunt păstrate separat pentru fiecare provider.
- **G3 – Canale:**
  - Ținere lungă (D-pad centru sau deget) pe un canal/card din Live, Filme, Seriale sau Favorite deschide un meniu cu **Adaugă la favorite / Scoate din favorite** și **Ascunde canalul**.
  - Canalele ascunse dispar din toate suprafețele de navigare pentru providerul curent și pot fi reactivate dintr-un ecran **Canale ascunse** (accesibil din meniul lateral), individual sau toate.
- **G4 – Subtitrări:**
  - Setare globală **Subtitrări automate (Română)** (implicit pornită).
  - Playerul alege automat subtitrarea românească din stream dacă există; la filme/seriale fără subtitrare în stream caută și descarcă gratuit o subtitrare românească; pe Live funcționează doar subtitrările din stream.
  - Meniu de subtitrări în player: oprite, piste embedded, subtitrarea descărcată, căutare manuală (titlu/an/sezon/episod), ajustare întârziere ±.
- **G5 – Dolby:**
  - Etichete clare cu codec-ul și limba în meniul audio (ex. „Română · Dolby Atmos · 5.1”), preferință automată pentru pista Dolby suportată de device, indicator **DOLBY VISION** când fluxul video curent este Dolby Vision.
  - Secțiune de diagnostice în Setări cu codecurile audio/video și tipurile HDR detectate pe device (decodere + capabilități display), ca să se vadă negru pe alb ce suportă TV box-ul.

## 3. Non-goals

- Nu se contopesc canalele mai multor provideri într-o listă unică (cerere explicită a utilizatorului: ar fi „harababură”).
- **Modifică** nu editează URL/host/credențiale; doar numele și actualizarea listei. Schimbarea credențialelor rămâne fluxul de adăugare/import listă.
- Nu se ascund episoade individuale sau sezoane; ascunderea se aplică canalelor de nivel superior (Live, film, serial părinte).
- Fără descărcare de subtitrări externe pentru canale Live (fără sincronizare fiabilă).
- Fără API-uri cu cont/cheie plătită, fără subtitrări incluse în APK, fără extindere FFmpeg nativă pentru Dolby.
- Fără setări de stil/redimensionare subtitrări, fără sincronizare cloud.
- Fără modificarea workflow-urilor GitHub CI.

## 4. Constraints

- Android nativ, Kotlin, Jetpack Compose, Media3/ExoPlayer `1.8.1`, OkHttp `4.12.0`, kotlinx.serialization; vocabular vizual existent (ImColors, ImPill, dialoguri Compose).
- Fără numele aplicației de referință în cod, stringuri, loguri, comentarii, commit-uri, branch-uri sau PR-uri.
- Fără Gradle/kotlinc local pe Termux; validare doar prin GitHub CI; branch + PR + merge după CI verde; niciodată push direct pe `main`; după fiecare push se rulează rutina Suricode și se repară toate findings `fix`/`rotate`.
- TV box: fără input injectat (`input keyevent`, tap-uri), fără `adb reboot`/`kill-server`; lansare doar cu `am start -n com.jarvis.iptv/.MainActivity`; fără instalare în timpul redării active; fără watcher-e adb lăsate în urmă.
- Telefonul (`emulator-5554`) e telefonul real al utilizatorului: fără dimensiuni/tap-uri de emulator.
- D-pad-ul TV e crucial: toate dialogurile/meniurile noi trebuie să fie complet operabile cu sus/jos/stânga/dreapta/centru/back, plus atingere pe telefon.
- Datele utilizatorului: credențialele providerilor rămân criptate; interogările de subtitrări trimit doar titlul/anul/sezonul/episodul, fără URL-uri, credențiale sau MAC.
- Compatibilitate la upgrade cu datele existente și cu backup-urile vechi.

## 5. Ce există acum (relevant pentru schimbare)

- `SourceState` (`data/repository/SourceRepository.kt`) are o singură sursă activă: `source`, `channels`, `providerGroups`, `savedLists`, `favorites` global, `hiddenGroups` global, `history`, `playbackPositions`. `SavedList` (`data/model/Models.kt`) are `id`, `name`, `source`, `channelCount`, `createdAt`, `updatedAt`; canalele fiecărei liste stau criptate în `filesDir/lists/<id>.enc` (`SourceStorage`, `EncryptedSourceStorage`).
- Activarea unei liste (`activateSavedList`) înlocuiește sursa curentă; badge-ul „Activ” în `ImPlaylistsScreen` compară `source.sourceId` cu lista. Rândul extins are doar butoanele Activează (dacă nu e activă) și Șterge.
- Deschiderea/importul unei surse (`loadM3uUrl`, `loadM3uRaw`, `loadXtream`, `loadStalker` → `persistLoad`) salvează lista și o face activă, înlocuind sursa curentă.
- `ImGroupsDialog` (`ui/im/ImDialogs.kt`) primește un singur `kind`; butonul din header e text simplu ne-clickabil; „Administrează” e ultimul rând; `imDialogKey` nu tratează stânga/dreapta; în modul manage „Gata” e rândul de jos, iar header-ul rămâne text.
- Ecranele Live/Browse au top bar cu pastilă de grup; `ImApp` ține ruta curentă și grupele `liveGroup`/`moviesGroup`/`seriesGroup` în `AppSettings` (globale).
- Nu există long-press pe canale, nu există favorite pe provider sau canale ascunse. Există favorite globale și grupuri ascunse globale.
- Playerul (`ui/player/PlayerScreen.kt`) pornește cu `C.TRACK_TYPE_TEXT` dezactivat; nu există subtitrări externe, căutare, cache sau setare globală. `collectTrackChoices`/`trackLabel` etichetează generic pista (label sau limbă sau MIME).
- Selecția audio e manuală prin ciclare (`cycleAudioSelection`), fără preferință pentru Dolby; nu există indicator de codec video/HDR și nici diagnostic de codecuri.
- Salvarea backup și restaurarea folosesc `BackupPayload` (`data/backup/BackupCodec.kt`, `formatVersion = 1`).
- Cheile de stringuri sunt în `res/values/strings_im.xml` (engleză) și `res/values-ro/strings_im.xml` (română).

## 6. Ce știm despre TV box (verificat pe 2026-12-26)

ADB pe `192.168.0.13:5555` a redevenit autorizat; `192.168.0.6:5555` rămâne `unauthorized`. Nu s-a injectat input și nu s-a schimbat nicio setare.

Device: `MiTV-AFKR0`, product `jaws`, Android 14, build `UKG3.250107.001.V816.0.1.0.UZFAABX`, SoC Amlogic S905X4.

Din `/vendor/etc/media_codecs*.xml` (incluse efectiv de `media_codecs.xml`):

- **Dolby Vision (video):** decodere `video/dolby-vision` hardware `c2.amlogic.dolby-vision.dvhe.decoder` (HEVC DV), `dvav` (AVC DV), `dav1` (AV1 DV), fiecare și variantă `.secure`, până la 4096x4096 / 4K60, cu adaptive-playback și tunneled-playback. XML-ul nu listează profilele; suportul exact pe profile (5/7/8) se confirmă la redare.
- **Dolby Audio:** `c2.amlogic.audio.decoder.ac3` (`audio/ac3`), `c2.amlogic.audio.decoder.eac3` (`audio/eac3`), `c2.amlogic.audio.decoder.ac4` (`audio/ac4`).
- **Alte audio:** DTS (`audio/vnd.dts`), DTS-HD (`audio/vnd.dts.hd`), DTS Express (`audio/vnd.dts.hd;profile=lbr`), MP1/MP2/FFmpeg audio.
- **Video:** HEVC, H.264, AV1, VP9, MPEG-2, MPEG-4, MJPEG, VC-1, plus decodere software pentru VP8/VP6/WMV/AVS etc.

Concluzie: TV box-ul are decodere hardware pentru Dolby Vision și Dolby Audio (inclusiv AC-4) și DTS; nu e nevoie de decodor software adăugat în APK. Media3/ExoPlayer 1.8.1 poate folosi aceste decodere hardware, iar `DefaultAudioSink` pornește din context și detectează passthrough-ul HDMI al device-ului.

## 7. Approaches

1. **Provideri activi multipli**
   - A. Contopirea canalelor ambilor provideri într-o singură listă. Respinse de utilizator: risc de dubluri, ID-uri identice, „harababură”.
   - **B. Provideri separați, fiecare cu starea lui, selector în meniul principal (aleasă).** Se păstrează modelul actual cu o singură listă încărcată în memorie, dar mai multe liste marcate active; comutarea încarcă lista aleasă. Necesită separarea stării pe provider (favorite, grupuri ascunse, canale ascunse, istoric, poziții redare, selecții de grup) și migrare.
2. **Zonele de selectare a providerului**
   - Pastile pe ecranele principale Live/Filme/Seriale/Favorite, vizibile doar când există ≥2 provideri activi (aleasă).
   - Meniu separat de provideri — respins: încarcă interfața.
3. **Reactivarea canalelor ascunse**
   - Extinderea dialogului de grupuri — respinsă: amestecă noțiunile.
   - **Ecran dedicat „Canale ascunse” în meniul lateral (ales).** Clar, găsibil, funcționează și pe telefon și pe TV.
4. **Subtitrări**
   - Doar piste embedded — respinsă: filmele/serialele IPTV nu au de obicei subtitrări în stream.
   - **Embedded + căutare/descărcare gratuită OpenSubtitles (legacy REST public, fără cont/cheie) + căutare manuală (aleasă).** Live doar embedded. Respinse: API-uri moderne cu cont/cheie obligatorie (barieră pentru utilizator, cotă partajată), subtitrări incluse în APK.
5. **Dialog de grupuri**
   - **Dialog unic cu taburi Live/Filme/Seriale (ales)**; alternativă respinsă: dialoguri separate pe tip, care nu îndeplinește cerința „în meniul principal să adaug și categoriile de filme și seriale”.
6. **Dolby**
   - **Media3 + decodere hardware, etichete/preferință/diagnostic și bază pentru Dolby Vision (aleasă).** TV box-ul are deja decoderele.
   - Extindere FFmpeg/software — respinsă: dependență nativă mare, build Termux/CI complicat, inutilă pe acest TV box.

## 8. Design

### 8.1 Provideri activi multipli și managerul de liste (G1)

**Identitate și stare.** Cheia de identitate a unui provider este `SavedList.id` (stabil la redenumire și actualizare). `SourceConfig.sourceId` rămâne unic per sursă salvată. În repo se adaugă:

- `activeListIds: Set<String>` (provideri activi) și `currentListId: String?` (providerul încărcat în `SourceState`), persistate și incluse în backup.
- Stare per provider, ținută într-un map intern în repository și persistată:
  - favorite: `Map<listId, Set<channelId>>`;
  - grupuri ascunse: `Map<listId, ProviderGroups>`;
  - canale ascunse: `Map<listId, Set<channelId>>`;
  - poziții de redare: `PlaybackPositionEntry` primește `listId: String? = null`; cheia efectivă e `(listId, channelId)`;
  - istoric: `WatchHistoryEntry` primește `listId: String? = null`; ecranele văd doar intrările providerului curent;
  - mementouri EPG: `EpgReminder` primește `listId: String? = null`, iar `idFor` devine `listId|channelId|startMs`; `hasReminder`/`withReminder` lucrează pe providerul curent, iar lista din Setări arată mementourile providerului curent; mementourile programate rămân active global (notificarea pornește indiferent de providerul selectat), dar sunt șterse când lista lor e ștearsă;
  - selecții de grup pe tip: în `AppSettings`, `Map<listId, GroupSelection(live, movies, series)>`, cu fallback pe câmpurile vechi `liveGroup/moviesGroup/seriesGroup` pentru providerul curent;
  - timestamp-uri de refresh: în `AppSettings`, `lastPlaylistRefreshByList: Map<listId, Long>` și `lastEpgRefreshBySource: Map<sourceId, Long>` (câmpurile vechi `lastPlaylistRefreshAtMs`/`lastEpgRefreshAtMs` rămân doar pentru migrare/fallback), ca un refresh al providerului A să nu ascundă că providerul B e învechit.
- `SourceState` păstrează câmpurile actuale pentru providerul curent (`source`, `channels`, `providerGroups`, `favorites`, `hiddenGroups`), plus:
  - `activeListIds`, `currentListId`, `hiddenChannelIds` (setul providerului curent), `savedLists` cu badge activ calculat după `activeListIds`;
  - `history` și `playbackPositions` deja filtrate/scope-ate la providerul curent, ca ecranele existente să nu se schimbe major.
- `favorites`/`hiddenGroups`/`hiddenChannelIds` din `SourceState` sunt întotdeauna valorile providerului curent; metodele `toggleFavorite(id)`, `toggleGroupHidden(kind, group)`, `toggleHiddenChannel(id)` etc. scriu în map-ul `currentListId`.

**Reguli de activare / comutare:**

- `activateSavedList(id)` (butonul **Activează**): dacă lista nu era activă, o adaugă în `activeListIds` (ceilalți rămân activi), o face `currentListId`, încarcă canalele ei din fișierul criptat și actualizează `SourceState` + draft-ul. Dacă lista era deja activă dar nu e curentă, doar o selectează ca curentă.
- `deactivateSavedList(id)` (butonul **Dezactivează**): elimină lista din `activeListIds`; dacă nu rămâne niciun provider activ, acțiunea e refuzată cu mesaj („Trebuie să rămână cel puțin un provider activ.”). Dacă lista dezactivată era cea curentă, se comută automat pe următorul provider activ (în ordinea din `savedLists`). Nu șterge nimic din date.
- `selectProvider(id)` (din selectorul de provider): schimbă `currentListId`, încarcă canalele listei (indicator de încărcare), păstrează `activeListIds`, actualizează draft-ul și lasă EPG-ul să se reîncarce pe noul `sourceId` (cache-ul EPG existent e deja pe `sourceId`). Grupul activ pe fiecare tip vine din selecția per provider; dacă grupul nu mai există, fallback `Toate`.
- Import listă nouă sau actualizare după nume (`persistLoad`, `saveCurrentList`): lista salvată devine activă și curentă, iar ceilalți provideri activi rămân activi; `activeListIds` include lista.
- `deleteSavedList(id)`: șterge fișierul și intrarea listei plus starea ei per provider (favorite, ascunse, poziții, selecții, mementouri EPG); dacă era activă o elimină din `activeListIds`; dacă era curentă comută pe alt provider activ, iar dacă nu mai există niciunul se comportă ca acum (sursă goală). Dacă lista ștearsă e ultima rămasă, aplicația ajunge în starea fără sursă.
- `moveSavedList` neschimbat; ordinea din selectorul de provider = ordinea din `savedLists` filtrată cu `activeListIds`.
- Auto-refresh-ul existent (`autoRefreshHours`) rămâne pentru providerul curent, dar se evaluează cu timestamp-ul per listă: la pornire și după fiecare comutare de provider (`selectProvider`/activare), dacă providerul curent nu are timestamp sau e mai vechi decât pragul, se pornește refresh-ul silențios pentru acel provider (actualizând `lastPlaylistRefreshByList[id]`). Ceilalți provideri activi se pot actualiza explicit din **Modifică**; `lastEpgRefreshBySource[sourceId]` se actualizează când EPG-ul sursei respective se încarcă. Setările și Diagnosticele afișează timestamp-urile providerului curent. (Apel al meu, vezi §10.)

**Selectorul de provider în meniul principal:**

- Se afișează doar când `activeListIds.size >= 2`, ca rând orizontal de pastile (nume provider, trunchiat cu ellipsis), selectat = `currentListId`.
- Locații: ecranele Live, Filme, Seriale și Favorite (`ImLiveTvScreen`, `ImBrowseScreen`). Pe Guide/Istoric/Căutare/Setări rămâne providerul curent (se poate comuta din ecranele principale sau din manager).
- D-pad: rândul e o zonă de focus proprie; stânga/dreapta mută focusul între pastile, centru/click comută providerul; sus/jos ies din rând. Pe touch, tap comută. În timpul încărcării se vede un indicator discret; la eroare se revine la providerul anterior și apare toast.
- Numele providerului curent apare în continuare în meniul lateral (ca acum).

**Rândul de listă din manager (`ImPlaylistsScreen`):**

- Cardul listei arată numele, subtitlul existent (tip + țintă mascată + canale) și badge **Activ** dacă `id in activeListIds` (nu doar pentru cea curentă). Lista curentă e indicată de selectorul de provider; în manager poate avea un marcaj discret „Curentă” sau rămâne doar badge-ul Activ (builder alege vizualul).
- La extindere (tap pe rând) apar trei butoane egale: **Activează** sau **Dezactivează** (stânga), **Modifică** (mijloc), **Șterge** (dreapta). Pentru o listă activă, butonul din stânga e **Dezactivează**; pentru una inactivă, **Activează**.
- Toate acțiunile sunt dezactivate cât timp `busy` este activ; toast-uri pentru succes/eroare.

**Dialogul „Modifică lista”:**

- Se deschide din butonul **Modifică**; titlu „Modifică lista”.
- Câmp text „Nume provider” precompletat cu numele curent al listei (max ~60 caractere, ca restul aplicației), plus două acțiuni:
  - **Salvează numele** → redenumește lista (`renameSavedList(id, newName)`): validare nume ne-gol și unic (fără diferență de majuscule) între celelalte liste; păstrează `id`, `source`, canalele, starea activă și poziția în listă. Dacă lista e curentă, actualizează `draft.listName` și numele din meniul lateral. Toast „Nume actualizat”.
  - **Actualizează lista** → re-descarcă lista din `SavedList.source` salvat (M3U URL / Xtream / Stalker) și înlocuiește canalele + `providerGroups` din fișierul listei și `channelCount`/`updatedAt`; dacă lista e curentă, actualizează și `SourceState.channels/providerGroups` + sursa activă salvată. Pentru `M3uFile` butonul e dezactivat/refuzat cu mesajul existent („Listele din fișier local nu pot fi actualizate automat.”). La eșec (rețea/credențiale/portal) lista veche rămâne intactă și se afișează eroarea; la succes toast „Listă actualizată” și închidere (sau rămânere cu status, builder alege).
- Starea de lucru (spinner) în dialog în timpul actualizării; refresh-ul folosește `sourceMutex` ca să nu se suprapună cu comutarea/ștergerea.
- Nu se editează URL/credențiale aici.

### 8.2 Grupuri: dialog unificat și D-pad (G2)

`ImGroupsDialog` devine un dialog pe tipuri multiple, cu acces la datele providerului curent:

```
[ Grupuri ]                        [ Administrează ]   ← buton real, focusabil
[ Live ] [ Filme ] [ Seriale ]                          ← taburi
hint
┌──────────────────────────────────────┐
│ Administrează                        │  ← primul rând în select mode
│ Toate                                │
│ Grup A                    (12)       │
│ ...                                  │
└──────────────────────────────────────┘
```

- **Taburi:** Live / Filme / Seriale (stringurile existente `im_menu_live/movies/series`). Tab-ul inițial = tipul ecranului curent (LIVE/MOVIES/SERIES); din Favorite (fără tip) se deschide pe Live sau pe ultimul tab folosit. Schimbarea tabului recalculează baza de canale (`ChannelFilters.forTab(channels, kind, emptySet())`), ordinea (`ProviderGroups.forKind`), grupurile ascunse și contoarele pentru tipul respectiv.
- **Zone de focus:** `HEADER_ACTION` (butonul din dreapta sus), `TABS` (rândul de taburi), `LIST` (lista). Toate sunt operabile cu D-pad și click/tap:
  - Din listă: sus/jos mută selecția; **dreapta** mută focusul pe butonul din header; sus de pe primul rând duce la taburi.
  - Pe butonul din header: centru/click activează; **stânga** revine în listă pe ultimul rând focusat; în select mode butonul e **Administrează** → intră în modul manage; în manage mode butonul e **Gata** → iese din manage mode (rămâne în dialog, în select mode).
  - Pe taburi: stânga/dreapta schimbă tabul; centru confirmă tabul curent; jos duce în listă (focus pe „Toate” sau pe grupul selectat dacă există).
  - Back: în manage mode iese din manage; altfel închide dialogul.
- **Mod selectare:** rândurile în ordine: **Administrează** (mereu primul), **Toate** (count = canalele de tipul curent), apoi grupurile vizibile (neascunse) în ordinea providerului, cu count și bifă pe grupul activ al tipului curent. Inițial focusul e pe grupul selectat (dacă e vizibil) sau pe „Toate”. Selectarea unui rând:
  - „Administrează” → intră în manage mode.
  - „Toate”/un grup → salvează grupul (`""` pentru Toate) în selecția providerului curent pentru tipul tabului; închide dialogul; dacă tipul tabului diferă de ruta curentă, navighează la ruta potrivită (LIVE/MOVIES/SERIES). Astfel alegerea unei categorii de filme/seriale din meniul principal te duce direct acolo.
- **Mod administrare (per tab):** primul rând este **Gata** (iese din manage mode, la fel ca butonul din header); apoi toate grupele tipului curent din ordinea providerului, inclusiv cele ascunse (marcate „ASCUNS”, ca acum), centru/click comută ascuns/visibil; la final **Ascunde toate** / **Arată toate** pentru tipul curent. Grupurile rămân stocate per provider (`hiddenGroupsByList`).
- Butonul din header nu mai e text static: are fundal de pastilă, stare de focus vizibilă și `clickable`, iar `Gata` funcționează din ambele locuri (header + primul rând).
- Se păstrează și ecranul de grupuri din Setări (`GroupsPane`), care lucrează pe providerul curent; ascunderea grupurilor din dialog și din Setări folosește aceleași date per provider.
- Sub meniul lateral nu se schimbă nimic pentru grupuri; pill-ul de grup din Live/Browse deschide acest dialog.

### 8.3 Canale: meniu pe ținere lungă, favorite, ascundere/reactivare (G3)

**Gest:**

- Pe TV: `KEYCODE_DPAD_CENTER` / `ENTER` / `NUMPAD_ENTER` ținut apăsat ~550–650 ms pe rândul/cardul focusat deschide meniul de canal; la eliberare scurtă se păstrează comportamentul actual (deschide/joacă). Imediat după declanșarea long-press, evenimentele repetate și ACTION_UP sunt consumate ca să nu pornească și redarea. Dacă focusul se mută sau apare altă tastă înainte de expirare, long-press-ul se anulează.
- Pe telefon: long-press pe rând/card (Compose `combinedClickable` / pointer) cu anulare la mișcare peste touch slop, ca să nu intre în conflict cu scroll-ul listei/grilajului.
- Zone: rândurile din Live (`ImLiveTvScreen`), cardurile din Filme/Seriale și Favorite (`ImBrowseScreen`). Fără long-press pe episoadele din panoul de serial sau pe ecranele de detalii.

**Meniul de canal (dialog mic, centrat):**

- Header: numele canalului.
- Opțiuni (focus sus/jos, centru execută, back anulează):
  1. **Adaugă la favorite** / **Scoate din favorite** (în funcție de `channel.id in source.favorites`) — folosește `toggleFavorite`.
  2. **Ascunde canalul** (iconiță eye-off) — adaugă `channel.id` în `hiddenChannelIds` pentru providerul curent, persistă, închide meniul, toast „Canal ascuns. Îl poți reactiva din Canale ascunse.” Rândul dispare din listă; focusul se mută pe cel mai apropiat rând rămas (sau starea goală).
- Meniul nu dă play la închidere/selectare.

**Filtrarea canalelor ascunse:**

- `hiddenChannelIds` (per provider) se aplică pe canalele de nivel superior (Live, filme, seriale părinte): sunt excluse din Live, Filme, Seriale, Favorite, Căutare, Ghid și din lista de zap a playerului (`PlayerChannels`). Implementarea centrală (filtrare la derivarea canalelor vizibile sau în `ChannelFilters` + punctele de zap) rămâne la latitudinea builderului, dar niciun ecran de navigare nu trebuie să mai arate canalul ascuns.
- **Istoric, seriale și redare:** un canal ascuns nu mai apare nici în ecranul Istoric (intrările rămân stocate, dar sunt filtrate cât timp canalul e ascuns; reactivarea le face din nou vizibile), nici ca punct de reluare. Ascunderea unui serial părinte ascunde serialul din grilă și ascunde/elimină din uz toate intrările și episoadele care îi aparțin: intrările de istoric cu `seriesId`-ul serialului (chiar dacă `channelId` e al episodului), panoul de seriale din player, auto-avansarea la episodul următor și lista de zap. Maparea episod → serial părinte se face prin `seriesId` (și prin id-ul părinte pentru canalele de nivel superior), nu doar prin `channelId`, pentru că episoadele au id-uri proprii. Dacă utilizatorul urmărește deja un episod în momentul ascunderii, redarea curentă continuă; politica se aplică la următoarea navigare/următorul playback.
- Ascunderea nu oprește redarea curentă și nu șterge canalul din fișierul listei, favorite, poziții sau istoric; doar îl scoate din navigare și din suprafețele de reluare/episoade cât timp e ascuns.
- Ascunderea unui serial părinte ascunde serialul din grila de seriale (episoadele se încarcă doar prin serialul părinte).

**Ecranul „Canale ascunse”:**

- Intrare nouă în meniul lateral (`ImSideMenu`) / rută nouă în `ImApp`, după Favorite/Istoric sau lângă Playlists (builder alege poziția vizuală), etichetă „Canale ascunse”.
- Afișează canalele ascunse ale providerului curent (join între `hiddenChannelIds` și canalele curente, deci ID-urile dispărute după refresh nu apar ca rânduri fantomă): nume, tip (Live/Film/Serial) și grup; fiecare rând are acțiunea **Reactivează** (centru/click sau buton). În capul listei, buton **Reactivează toate** (activ când există canale ascunse; golește setul providerului curent, inclusiv ID-urile dormite).
- Stare goală: „Nu ai canale ascunse.”; back revine la meniul anterior ca la celelalte ecrane.
- D-pad: sus/jos între rânduri/butonul „Reactivează toate”, centru acționează, back iese.
- La reactivare canalul reapare imediat în listele/grilajele providerului curent.

### 8.4 Subtitrări globale românești (G4)

**Setare globală:**

- În `AppSettings`: `subtitlesEnabled: Boolean = true` (implicit pornit la upgrade) și `subtitleLanguage: String = "ro"` (pentru acum UI-ul și căutarea vizează doar româna; câmpul rămâne extins ulterior).
- În Setări → Redare (`ImPlaybackSettingsPane`) se adaugă un card „Subtitrări” cu toggle **Subtitrări automate (Română)** și text explicativ scurt (alege româna din stream; descarcă de pe OpenSubtitles la filme/seriale; pe Live doar din stream). Toggle-ul se aplică imediat setării, iar politica de selecție se aplică la următoarea redare/următorul `onTracksChanged`.
- Meniul de subtitrări din player este disponibil întotdeauna, indiferent de toggle.

**Politica de selecție automată:**

- La pornirea redării, dacă `subtitlesEnabled == true`: nu se mai dezactivează orbește `TRACK_TYPE_TEXT`; se ascultă `onTracksChanged`.
- Ordinea de prioritate pe durata unei redări:
  1. Alegerea manuală a utilizatorului în playback-ul curent (inclusiv „Oprite”) are prioritate absolută și nu mai e suprascrisă de automatisme.
  2. Dacă există o pistă text embedded în română — limbaj `ro`, `ron`, `rum` (case-insensitive) sau label care conține „română”/„romanian”/„ro” ca token — se selectează automat (prima potrivire) prin `TrackSelectionOverride`, ca la selecția text existentă.
  3. Dacă nu există pistă embedded în română:
     - pentru `ChannelKind.VOD` și `ChannelKind.SERIES`: se pornește o singură căutare automată OpenSubtitles pe playback-ul curent; dacă găsește o potrivire sigură, descarcă SRT-ul, îl atașează ca subtitrare externă și îl selectează automat;
     - pentru `ChannelKind.LIVE`: nu se caută online; rămâne fără subtitrare (sau utilizatorul alege manual din meniu).
  4. Dacă nu se găsește nimic, subtitrarea rămâne oprită; nu se blochează redarea și nu se afișează dialog modal (eventual un mesaj discret/toast).
- Dacă `subtitlesEnabled == false`: comportamentul de pornire rămâne cel actual (text dezactivat, oprit), dar meniul manual poate activa o pistă.

**Meniul de subtitrări din player:**

- Butonul HUD de subtitrări nu mai ciclă orbește; deschide un dialog/panou „Subtitrări” (focus D-pad sus/jos, centru, back):
  - **Oprite** — oprește textul pentru playback-ul curent și marchează alegere manuală.
  - Pistele embedded suportate (etichetate cu limbă/codec, ex. „Română (stream)”, „Engleză (stream)”).
  - Subtitrarea externă aplicată, dacă există („Română (descărcată)”).
  - **Caută subtitrare…** (doar VOD/SERIES) — deschide dialogul de căutare manuală.
  - **Întârzie / Avansează** cu pași de 0,5 s (interval ±10 s) și **Resetează** pentru subtitrarea curentă; valoarea curentă e afișată (ex. „Întârziere: +0.5 s”). Se resetează la schimbarea canalului.
- Selectarea unei piste aplică `TrackSelectionOverride` ca acum și setează alegerea manuală.

**Căutarea manuală (dialog):**

- Câmpuri editabile: **Titlu** (precompletat), **An** (opțional, precompletat dacă e detectat), **Sezon** și **Episod** (doar pentru seriale, precompletate din `channel.seasonNumber/episodeNumber`), buton **Caută**.
- Precompletarea titlului:
  - film: numele canalului curățat de prefixe/sufixe de provider și marcaje de calitate (ex. „RO:”, „4K”, „FHD”, „[..]”, extensii), anul extras din paranteze sau token de 4 cifre (19xx/20xx), restul păstrat;
  - serial: numele serialului părinte (`seriesParent.name`, adică partea dinaintea lui „ · ”), sezonul și episodul din `channel`.
- Rezultatele se listează cu numele release-ului, anul/episodul (dacă există) și numărul de descărcări; selectarea unui rezultat îl descarcă și îl aplică; buton/back pentru revenire. Stări: încărcare, eroare cu reîncercare, niciun rezultat.
- Pentru LIVE, opțiunea de căutare lipsește (eventual text „Doar subtitrări din stream pentru Live”).

**Integrarea OpenSubtitles (gratuit, fără cont/cheie):**

- Client nou în `data/subtitles/` peste OkHttp (timeout-uri rezonabile, ex. 10 s connect / 20 s read; `User-Agent: JarvisIPTV/<versionName>`; fără API key, fără cont). Endpoint legacy public: `https://rest.opensubtitles.org/search/...` cu `sublanguageid-rum` (română) și parametri de căutare (query, opțional year/season/episode); descărcarea folosește `SubDownloadLink` din rezultate. Structura exactă a request-urilor și eventualul fallback la căutare doar după query + filtrare client-side se validează cu MockWebServer și manual.
- Răspunsul JSON se parsează defensiv (câmpuri: ID fișier, nume fișier/release, an, sezon, episod, descărcări, format, link descărcare, limbă). Se ignoră intrările fără link sau fără limbă română.
- **Potrivire automată:** funcție pură de scor care preferă: potrivire de titlu normalizat, an (dacă e cunoscut), sezon+episod (la seriale), suprapunere de tokeni între numele release-ului/fișierului și numele canalului, apoi popularitatea (descărcări). Sub un prag minim de încredere nu se aplică automat (se poate folosi căutarea manuală).
- **Descărcare și conversie:** conținutul poate fi `.gz` (magic `1F 8B`) sau SRT simplu; se decomprimă, se decodează ca UTF-8 strict, cu fallback Windows-1250 (diacritice românești) apoi ISO-8859-2/Latin-1, se normalizează newline-urile și se salvează UTF-8 `.srt` în cache-ul aplicației (`filesDir/subtitles/`), cu nume hash determinist pe (listId/titlu/an/sezon/episod/limbă/fileId); limită de cache (ex. ~20 MB sau 100 fișiere, se elimină cele mai vechi). Nu se loghează textul subtitrării.
- **Atașare la player:** se construiește un `MediaItem` cu `SubtitleConfiguration` (MIME SRT, limbă `ro`, label „Română (descărcată)”). La aplicarea unei subtitrări externe în timpul redării (VOD/serial), se păstrează poziția curentă, starea play/pause, viteza și selecția audio, apoi se reia redarea cu noua configurație (fără a reveni la început și fără a redeclanșa fluxul de rezumare salvat); dacă aplicarea eșuează, rămâne pista anterioară. Pe Live nu se atașează subtitrări externe.
- Erorile auto sunt înghițite cu log (fără a deranja redarea); erorile din căutarea manuală sunt afișate în dialog cu posibilitatea de reîncercare.
- Se respectă limita rezonabilă de utilizare: o căutare automată per playback/pornire canal; căutările manuale pornesc doar la apăsarea butonului.

### 8.5 Dolby audio/video (G5)

**Diagnostic codecuri (Setări → Diagnostice):**

- Card nou „Audio și video” în `ImDiagnosticsPane`, calculat la deschidere din `MediaCodecList` + capabilitățile display-ului curent (`HdrCapabilities`):
  - audio decodere detectate: Dolby Digital (AC-3), Dolby Digital Plus / Atmos (E-AC-3), Dolby AC-4, DTS, DTS-HD, Dolby TrueHD, AAC, FLAC, Opus etc. (bife pentru cele găsite, text clar);
  - video decodere: Dolby Vision (HEVC DV / AVC DV / AV1 DV), HEVC, AV1, H.264, VP9 etc.;
  - HDR display suportat: Dolby Vision, HDR10, HDR10+, HLG.
- Se loghează o singură dată la cerere/deschidere (`JarvisLog.i("CODECS ...")`), fără date sensibile. Logica de formatare/capabilități se separă în funcții pure testabile; interogarea Android rămâne subțire.

**Etichete piste audio:**

- `trackLabel`/`collectTrackChoices` din player se înlocuiesc cu un helper pur (ex. `PlayerTrackLabels`) care compune eticheta din limbă + codec + canale:
  - codecuri: `audio/ac3` → „Dolby Digital (AC-3)”, `audio/eac3` / `audio/eac3-joc` → „Dolby Digital Plus (E-AC-3)” / „Dolby Atmos (E-AC-3 JOC)”, `audio/ac4` → „Dolby AC-4”, `audio/true-hd` → „Dolby TrueHD”, `audio/vnd.dts` → „DTS”, `audio/vnd.dts.hd` → „DTS-HD”, `audio/mp4a-latm` → „AAC”, `audio/opus` → „Opus”, `audio/flac` → „FLAC”, etc.;
  - canale: 1.0 / 2.0 / 5.1 / 7.1 din `channelCount` când e cunoscut;
  - limbă: nume prietenos (Română, Engleză etc.) cu fallback pe codul de limbă.
  - Exemple: „Română · Dolby Atmos · 5.1”, „Engleză · Dolby Digital Plus · 5.1”, „Română · AAC · 2.0”. Etichetele apar în meniul/bara HUD de audio (trunchiate elegant în HUD, complete în dialog dacă există).
- Se adaugă dialog/selector de piste audio? Nu e obligatoriu: ciclarea existentă cu etichete mai bune e suficientă pentru scop; builder poate păstra ciclarea.

**Selecția automată a pistei audio:**

- Setare nouă `preferDolbyAudio: Boolean = true` în `AppSettings`, toggle în Setări → Redare lângă setarea de subtitrări: **Preferă Dolby când există**.
- La `onTracksChanged`, cât timp utilizatorul nu a ales manual o pistă în playback-ul curent și `preferDolbyAudio` este pornit:
  - se iau în calcul doar pistele audio suportate (`group.isTrackSupported(index)`);
  - dacă există cel puțin o pistă Dolby: se alege cea mai bună după ierarhie (Atmos/TrueHD > E-AC-3 / AC-4 > AC-3), iar la egalitate: limba română (`ro`/`ron`/`rum`), apoi limba sistemului, apoi prima;
  - se aplică `TrackSelectionOverride` ca la selecția manuală și se reflectă în `audioSelection`/eticheta HUD;
  - dacă nu există pistă Dolby suportată, se lasă selecția implicită ExoPlayer.
- Dacă `preferDolbyAudio` e oprit, comportamentul audio rămâne cel actual. Selecția manuală a utilizatorului are prioritate pentru playback-ul curent; la următoarea redare se reaplică politica automată.
- TV box-ul are decodoare AC3/EAC3/AC4; `DefaultAudioSink` Media3 detectează din context passthrough-ul HDMI și decodează hardware unde e cazul; nu se impune un sink custom inițial.

**Dolby Vision (video):**

- Se folosește suportul Media3 1.8.1 pentru `video/dolby-vision` cu decodoarele hardware; nu se forțează software și nu se dezactivează tipul video. Se activează fallback-ul de decodor (`DefaultRenderersFactory.setEnableDecoderFallback(true)` sau echivalentul din versiunea folosită; builder verifică API-ul exact la compile).
- Se detectează formatul video selectat: MIME `video/dolby-vision` sau codec string `dvhe`/`dvh1`/`dav1` → se afișează un chip discret **DOLBY VISION** în overlay-ul playerului (lângă informațiile de redare); opțional HDR10/HDR10+/HLG pentru celelalte formate HDR.
- Profile: decodoarele listate acoperă DV HEVC/AVC/AV1 până la 4K60; se testează pe TV cu fluxuri reale profile 5 și 8 (uzuale în streaming) și, dacă apare conținut profile 7 dual-layer, se acceptă comportamentul Media3 (fallback pe stratul de bază HDR10 sau eroare de codec dacă decodorul nu suportă profilul), fără decoder software propriu.
- Se verifică pe TV box cu fluxuri reale (audio AC3/EAC3/Atmos + video DV) și se notează rezultatul în PR/raport; logurile `PLAYER` extinse cu codec-ul video/audio selectat (fără URL-uri/credențiale) ajută diagnosticarea.

## 9. Compatibilitate, migrare și backup

- **Migrare date existente (o singură dată, idempotentă, la `hydrate`):**
  - Dacă există `source` curent + canale și nu există listă salvată cu același `sourceId`, se creează o listă salvată pentru sursa curentă (nume din `draft.listName` sau nume automat), cu fișierul ei de canale. Apoi `activeListIds = {id}` și `currentListId = id`.
  - Dacă există deja listă potrivită: `activeListIds = {id}`, `currentListId = id`.
  - `favorites`, `hiddenGroups`, `liveGroup/moviesGroup/seriesGroup` vechi se atribuie providerului curent; intrările vechi din `history`/`playbackPositions` primesc `listId = currentListId`; mementourile EPG vechi primesc `listId = currentListId` și li se recalculează id-ul; `lastPlaylistRefreshAtMs`/`lastEpgRefreshAtMs` vechi se copiază în map-urile per listă/sursă pentru providerul curent.
  - Dacă nu există sursă curentă: `activeListIds` rămâne gol până la primul import (sau dacă există liste salvate dar niciuna activă, se păstrează comportamentul fără sursă până la activare).
  - Se păstrează compatibilitatea cu fișierele de listă existente (`filesDir/lists/<id>.enc`).
- **Backup:** `BackupPayload` primește `formatVersion = 2` cu `activeListIds`, `currentListId`, starea per provider (favorite, grupuri ascunse, canale ascunse, selecții de grup, istoric/poziții cu `listId`, mementouri EPG cu `listId`, timestamp-uri per listă/sursă) și `settings`. Decodarea backup-urilor v1 rămâne funcțională și aplică aceeași migrare ca la upgrade; test roundtrip v2 + restore v1.
- **Ștergere/curățare:** ștergerea listei curăță fișierul listei și intrările per provider; backup-ul include doar stări asociate listelor existente.

## 10. Decizii luate de mine (de verificat la citire)

- Selectorul de provider aparține ecranelor Live/Filme/Seriale/Favorite și apare doar cu ≥2 provideri activi; comutarea încarcă lista din fișierul criptat.
- Ultimul provider activ nu poate fi dezactivat; ștergerea ultimei liste active duce în starea fără sursă, ca acum.
- **Modifică** = redenumire + actualizare din sursa salvată; nu editează credențiale.
- Auto-refresh-ul existent rămâne doar pe providerul curent, dar cu timestamp-uri per listă/sursă și reevaluare la comutarea providerului; ceilalți se actualizează explicit din **Modifică**. Setările și Diagnosticele arată timestamp-urile providerului curent.
- Ecranul **Canale ascunse** stă în meniul lateral și lucrează pe providerul curent; se ascund doar canale de nivel superior (nu episoade individuale). Ascunderea exclude canalul din toate suprafețele de navigare, inclusiv din Istoric și din reluare; ascunderea serialului părinte exclude și episoadele/intrările sale (prin `seriesId`) din istoric, panoul de seriale, auto-avansarea episodului următor și zap. Datele rămân stocate, iar reactivarea le readuce.
- Starea per provider acoperă favorite, grupuri ascunse, canale ascunse, selecții de grup, istoric, poziții de redare și mementouri EPG (mementourile programate încă funcționează global, dar sunt curățate la ștergerea listei); EPG și timestamp-urile lui rămân pe `sourceId` (deja separat).
- Subtitrări: toggle global implicit **pornit**, limbă fixă română în acest batch; Live doar embedded; filme/seriale primesc căutare automată + manuală OpenSubtitles (legacy public, fără cont); fără potrivire sigură nu se aplică automat; cache local; nu blochează redarea.
- Ajustarea de întârziere subtitrări se aplică per playback (reset la schimbare canal), pași 0.5 s, max ±10 s.
- Dolby: **Preferă Dolby** implicit pornită; politica alege Dolby doar dintre piste suportate, cu româna și limba sistemului ca tie-break; selecția manuală are prioritate per playback; fără decodor software adăugat.
- Diagnosticele de codecuri apar în Setări → Diagnostice, nu în ecranul principal.

## 11. Ce rămâne de decis de builder

- Numele exacte ale cheilor de persistență, forma exactă a metodelor din `SourceStorage`/`SourceRepository` și mecanica migrării (inclusiv idempotența).
- Mecanismul exact Media3 pentru atașarea subtitrării externe fără pierderea poziției și pentru offset-ul de timp (ex. `SubtitleConfiguration` + re-prepare controlată sau wrapper de renderer text).
- Structura exactă a șabloanelor de căutare OpenSubtitles (query + year/season/episode), pragul de scor pentru auto-potrivire și ordinea exactă a ierarhiei Dolby.
- Vocabularul vizual exact al noilor componente (selector provider, dialog Modifică, meniu long-press, ecran Canale ascunse, dialog subtitrări, card diagnostice) în limitele design-ului existent.
- Împărțirea pe PR-uri echipei de implementare (recomandat în ordinea 1–5, fiecare PR buildabil și cu CI verde), formulările exacte ale stringurilor EN/RO și organizarea testelor.

## 12. Testare și verificare

- **Unit tests (JUnit, `app/src/test`):**
  - repository: activare multiplă, dezactivare (inclusiv refuzul ultimului activ), comutare provider, ștergere cu comutare, import nou care păstrează activii, redenumire validă/duplicat, refresh listă (succes, eșec păstrează datele, M3uFile refuzat), izolarea favoritelor/grupurilor/canalelor ascunse/istoric/poziții/mementourilor între provideri, curățarea mementourilor la ștergerea listei, timestamp-uri de refresh per listă și auto-refresh la comutarea providerului;
  - filtrare canale ascunse: istoric (inclusiv episoade ale unui serial ascuns prin `seriesId`), reluare, panou seriale, auto-avansare episod următor, zap, favorite, căutare, ghid; reactivarea readuce intrările;
  - migrare din `PersistedData` vechi (cu/fără listă potrivită, mementouri și timestamp-uri) și backup v1→v2;
  - grupuri: selecție per provider/tip, fallback pe Toate, date pentru toate cele 3 taburi;
  - subtitrări: curățare titlu extras an/sezon/episod, potrivire limbă română embedded, parsare răspuns OpenSubtitles, decomprimare gzip, decodare UTF-8/Windows-1250, scor de potrivire, cheie cache, decizie auto pe tip (Live fără căutare);
  - Dolby: etichete audio (AC3/EAC3/JOC/AC4/DTS/AAC, canale, limbă), alegere pistă Dolby cu tie-break și fallback, detectare badge Dolby Vision/HDR.
  - Se păstrează verzi toate testele existente.
- **CI:** build + teste prin workflow-urile existente, fără modificarea lor; PR + CI verde înainte de merge; după fiecare push se rulează rutina Suricode (repo id existent) și se tratează toate findings `fix`/`rotate`.
- **Verificare manuală (după release/install):**
  - pe telefon și pe TV box (cu telecomanda, fără input injectat): manager cu 2 provideri activi, comutare, Modifică (nume + refresh), dialog grupuri cu D-pad dreapta + Gata + taburi, long-press favorit/ascundere + reactivare, subtitrări embedded + descărcate + căutare manuală + offset, redare fluxuri Dolby (AC3/EAC3/Atmos) și Dolby Vision; verificare loguri `PLAYER`/`CODECS` prin `logcat -d` și capturi `screencap` (fără tap-uri).
  - Se respectă regulile TV box (fără instalare în timpul redării, fără reboot/kill-server, fără watcher-e rămase).
- **Criterii de acceptare:** toate G1–G5 funcționează pe TV cu D-pad, pe telefon cu atingere, datele vechi nu se pierd, backup-ul vechi se restaurează, iar un eșec de rețea pentru subtitrări/refresh nu blochează sau corupe redarea/listele.

## 13. Riscuri cunoscute

- OpenSubtitles legacy public poate limita temporar cererile sau poate fi indisponibil; soluția e căutarea manuală + reîncercare, fără a bloca redarea. Titlurile din IPTV sunt neuniforme, de aceea există căutare manuală.
- Atașarea subtitrării externe prin re-preparare poate produce un mic rebuffer la filme/seriale; se păstrează poziția și starea redării.
- Dolby Vision profile 7 (dual-layer) poate să nu fie suportat de decodorul hardware; profilele 5/8 sunt ținta de testare pe TV box. Fluxurile DV din MPEG-TS/HLS depind și de semnalizarea containerului.
- Refactorul multi-provider atinge repository/storage; testele de migrare și izolare sunt obligatorii ca să nu apară amestec de date între provideri (ID-uri numerice Xtream identice).
- Câmpurile text din căutarea manuală pe TV depind de tastatura sistemului (există deja precedent în formularul de liste).
