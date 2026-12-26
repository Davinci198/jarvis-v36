# Categorii mixte + Stage 2–3 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Adaugă categorii mixte personalizate între provideri, dialogul de grupuri unificat și meniul pe ținere lungă / canale ascunse.

**Architecture:** Categoriile sunt liste ordonate de referințe `ChannelRef(listId, channelId)` stocate criptat, rezolvate de `SourceRepository` din fișierele criptate ale providerilor și din starea curentă. Redarea dintr-o categorie comută providerul curent pe proprietarul canalului și folosește `PlaybackTarget` pentru zap/istoric/episoade.

**Tech Stack:** Kotlin, Jetpack Compose, Media3, kotlinx.serialization, JUnit4.

**Spec:** `docs/superpowers/specs/2026-12-26-categorii-mixte-design.md` + `docs/superpowers/specs/2026-12-26-multiprovider-grupuri-subtitrari-dolby-design.md` (§8.2–8.3).

## Global Constraints

- Fără build/test local pe Termux; validare doar prin GitHub CI (`.github/workflows/android-native.yml`, fără modificarea workflow-urilor).
- Branch + PR; niciodată push direct pe `main`.
- După fiecare push: Suricode `start_scan` → așteptare `expectedFinishAt` → `get_scan_status` → `get_scan_fixes`; toate `fix`/`rotate` se repară.
- Text UI în EN (`values`) și RO (`values-ro`), prin `AppMessages` în cod.
- D-pad complet + touch pentru toate controalele noi.
- Fără numele aplicației de referință în cod/stringuri/loguri/commituri.
- Fără scripturi Python de editare; Python doar citire/validare. Editare doar cu `edit`/`write`.
- Datele utilizatorului rămân criptate; fără credențiale/URL-uri în loguri noi.
- TV box: fără input injectat/reboot/instalare în timpul redării; fără watcher-e lăsate.
- Telefon `emulator-5554`: fără comenzi de emulator.

## Review Focus

- Canal cu același ID în două providere: categoria și playerul nu trebuie să le confunde (cheie `listId|channelId`).
- Provider dezactivat / canal lipsă după refresh: categoria nu trebuie să pornească redarea și nu trebuie să șteargă silent referințele.
- Canal ascuns în providerul lui: dispare din categorie, favorite, căutare, ghid, istoric, zap; reapare la reactivare.
- Back din player/categorie: nu trebuie să schimbe providerul sau ruta neintenționat.
- Ținere lungă pe TV: OK scurt încă pornește canalul; OK lung deschide meniul fără a porni redarea.

---

### Task 1: Model + storage + backup pentru categorii

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/model/CustomCategories.kt`
- Modify: `data/storage/SourceStorage.kt`, `data/storage/EncryptedSourceStorage.kt`, `data/backup/BackupCodec.kt`
- Test: `data/backup/BackupCodecTest.kt`, `data/storage/EncryptedSourceStorageTest.kt`

- [ ] Adaugă `ChannelRef`, `CustomCategory`, `ResolvedCategoryEntry`, `ResolvedCustomCategory`, `PlaybackTarget`.
- [ ] Adaugă `customCategories` în `PersistedData`, `SourceStorage.saveCustomCategories` (default no-op), `EncryptedSourceStorage` (criptat, cheie `jarvis.customCategories.v1`), `BackupPayload` + `formatVersion = 3` în build.
- [ ] Teste: roundtrip criptat categorii, backup v3 păstrează categoriile, restore v1/v2 fără categorii rămâne valid.

### Task 2: Repository categorii

**Files:**
- Modify: `data/repository/SourceRepository.kt`
- Test: `data/repository/SourceRepositoryTest.kt`

- [ ] `SourceState.customCategories`, `customCategoriesState`, încărcare în `hydrate`, salvare/restaurare backup cu filtrare referințe, curățare la `deleteSavedList`.
- [ ] CRUD: `createCategory`, `renameCategory`, `deleteCategory`, `toggleCategoryMembership`, `removeFromCategory`; validări nume (gol, >60, duplicat ignorând case) cu `AppMessages`.
- [ ] Cache în memorie pentru canalele providerilor + `resolveCategories()`: rezolvă `(listId, channelId)`, marchează provider inactiv/canal lipsă, exclude canalele ascunse, invalidează cache-ul la refresh/save/delete/restore.
- [ ] Teste: CRUD, duplicat, toggle fără duplicate, rezolvare provider activ/inactiv/lipsă, canal ascuns exclus, ștergere provider curăță ref, cache invalidat după refresh, backup roundtrip.

### Task 3: ViewModel + playback cross-provider

**Files:**
- Modify: `ui/JarvisUiState.kt`, `ui/JarvisViewModel.kt`
- Test: `ui/JarvisViewModelTest.kt`

- [ ] `resolvedCategories` în UI recalculat la schimbările repo; `activeListId` setat la `playChannel`.
- [ ] Metode suspend create/rename/delete + toggle/remove membership cu toast-uri.
- [ ] `playTarget`, `playCategoryEntry(entry, onStarted)`, `withProvider(listId, onReady)` cu `Mutex`; erorile afișate ca toast fără a porni canalul vechi.
- [ ] Teste: rezolvare în UI, comutare provider la `playCategoryEntry` și `playTarget`, provider inactiv nu pornește, `withProvider` comută o singură dată.

### Task 4: Player targets + hidden filtering

**Files:**
- Modify: `ui/player/PlayerScreen.kt`, `ui/player/PlayerChannels.kt`, `ui/im/ImApp.kt`
- Create: `ui/channels/ChannelVisibility.kt`
- Modify: `ui/channels/ChannelFilters.kt`, `ui/channels/ChannelHistory.kt`
- Test: `ui/player/PlayerChannelsTest.kt`, `ui/channels/ChannelFiltersTest.kt` (nou `ChannelVisibilityTest.kt`)

- [ ] `ChannelVisibility`: canal ascuns, episod al serialului părinte ascuns, intrare de istoric ascunsă; integrare în `ChannelFilters.forTab/filter` opțional.
- [ ] `PlayerChannels.forPlayer` primește `hiddenChannelIds` și exclude canalele/episoadele ascunse; `ChannelHistory.recentLive` la fel.
- [ ] `PlayerScreen`: `zapTargets`, `scopeCategoryId`, `PlaybackTarget` peste tot (picker, zap, prev/next, istoric, episoade, arhivă), picker fără grupuri de provider în categorie; chei LazyColumn unice la ID-uri duplicate.
- [ ] Teste pure pentru vizibilitate și `forPlayer` cu hidden.

### Task 5: Dialog grupuri unificat + helper testabil

**Files:**
- Modify: `ui/im/ImDialogs.kt`
- Create: `ui/im/ImGroupDialogModel.kt`
- Modify: `ui/im/ImLiveTvScreen.kt`, `ui/im/ImBrowseScreen.kt`, `ui/im/ImApp.kt`
- Test: `ui/im/ImGroupDialogModelTest.kt`

- [ ] Extrage modelul de rânduri/focus într-un helper pur (taburi, select/manage, categorii, grupuri, mapare index → acțiune).
- [ ] Rescrie `ImGroupsDialog`: header focusabil, taburi, zone de focus, D-pad stânga/dreapta/sus/jos/centru/back, secțiune Categorii + Categorie nouă, grupuri per tab, manage `Gata`/ascunde/arată.
- [ ] Actualizează apelurile din Live/Browse și navigarea pe ruta potrivită + categorie.
- [ ] Teste helper: focus, trecere tab, conținut select/manage, indexuri.

### Task 6: Meniu canal + canale ascunse + ecrane

**Files:**
- Create: `ui/im/ImChannelMenu.kt`, `ui/im/ImCenterHold.kt`, `ui/im/ImHiddenChannelsScreen.kt`, `ui/im/ImCategoryScreen.kt`, `ui/im/ImCategoryDialogs.kt`
- Modify: `ui/im/ImTheme.kt`, `ui/im/ImRoutes.kt`, `ui/im/ImApp.kt`, `ui/im/ImLiveTvScreen.kt`, `ui/im/ImBrowseScreen.kt`, `ui/im/ImSearchScreen.kt`, `ui/im/ImGuideScreen.kt`, `ui/im/ImHistoryScreen.kt`, `ui/im/ImSeriesPanel.kt`, `ui/player/PlayerScreen.kt`
- Modify strings: `res/values/strings_im.xml`, `res/values-ro/strings_im.xml`
- Test: `ui/im/ImCenterHoldTest.kt` (sau helper pur), `ui/channels/ChannelVisibilityTest.kt`

- [ ] `imChannelGestures` (tap + long-press touch) în `ImTheme.kt`; controller ținere lungă D-pad; integrare în Live/Browse/Category.
- [ ] `ImChannelMenuDialog` (MENU/CATEGORII, favorite/ascunde/categorii/categorie nouă/scoate din categorie).
- [ ] `ImHiddenChannelsScreen` + rută + meniu lateral + filtrare hidden în Live/Browse/Search/Guide/Istoric/player/serii.
- [ ] `ImCategoryScreen` + `ImCategoryDialogs` + rută `CATEGORY` + back stack logic în `ImApp` + apeluri `playCategoryEntry`/`withProvider`/`playTarget`.
- [ ] Toate stringurile EN/RO.

### Task 7: Verificare finală + PR

- [ ] Rulează verificări statice locale (grep, diff check, XML valid, fără nume interzis) fără build local.
- [ ] Commit + push pe branch, așteaptă CI (`testDebugUnitTest assembleRelease`), repară orice eroare și reîncearcă.
- [ ] Rulează Suricode după push; repară toate `fix`/`rotate`; rescan până confirmă.
- [ ] Deschide PR, verifică CI verde, merge.
