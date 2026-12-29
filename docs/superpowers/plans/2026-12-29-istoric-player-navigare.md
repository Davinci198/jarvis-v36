# Istoric în player, reluare seriale și navigare rapidă — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dialogul de închidere a playerului oferă Istoric + scurtături Live/Filme/Seriale, istoricul din player acoperă toate tipurile cu progres, iar serialele reiau ultimul episod și poziția salvată fără confirmare.

**Architecture:** Funcții pure testabile (`SeriesResume`, `PlayerHistory`, `PlayerResume`) + integrare Compose în `PlayerScreen`/`PlayerExitConfirmDialog`/`HistoryPanel`/ecranele de seriale și `ImApp`; durata se adaugă backward-compatible în `PlaybackPositionEntry`.

**Tech Stack:** Kotlin, Jetpack Compose, kotlinx.serialization, JUnit4.

**Spec:** `docs/superpowers/specs/2026-12-29-istoric-player-navigare-design.md`

## Global Constraints

- Fără dependențe Gradle noi.
- `durationMs: Long = 0L` cu default în modele/semne, ca JSON-ul și apelurile existente să rămână compatibile.
- Strings în perechi `values/strings_*.xml` + `values-ro/strings_*.xml`.
- Build/test doar prin GitHub CI (`./gradlew testDebugUnitTest assembleRelease --no-daemon`).
- Fără modificări de workflow fără aprobare explicită.

## Review Focus

- Intrare istoric cu serial al cărui episod nu e în lista de canale: rămâne în listă și se rezolvă la selectare; eșecul afișează mesaj, nu blochează playerul.
- Istoric cu mai multe episoade din același serial: apare doar ultimul episod, iar selectarea lui pornește exact acel episod.
- Poziție salvată fără durată (date vechi): progresul nu se afișează ca bară, dar timpul rămas vizibil.
- Serial cu sezonul vizionat lipsă din lista reîncărcată: fallback la S1E1 fără crash.
- Ieșirea din player cu focus pe „Istoric" nu pornește redarea accidental și nu lasă dialogul deschis peste panou.

---

### Task 1: Durata în pozițiile salvate

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/model/PlaybackPositions.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/player/PlayerScreen.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/model/PlaybackPositionsTest.kt`

**Interfaces:**
- Produces: `PlaybackPositionEntry.durationMs: Long = 0L`; `PlaybackPositions.record(existing, channelId, positionMs, updatedAt, listId = null, durationMs = 0L)`; `SourceRepository.recordPlaybackPosition(channelId, positionMs, durationMs = 0L)`; `JarvisViewModel.savePlaybackPosition(channelId, positionMs, durationMs = 0L)`.

- [ ] **Step 1: Write failing tests** for `record` storing duration, preserving previous duration on 0, and `positionFor` unchanged.
- [ ] **Step 2: Run tests** via CI or compile check after implementing (no local Gradle).
- [ ] **Step 3: Implement** `durationMs` field + default params; `PlayerScreen.saveCurrentPosition` passes `duration`.
- [ ] **Step 4: Verify tests pass.**
- [ ] **Step 5: Commit.**

### Task 2: `SeriesResume` model + tests

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/model/SeriesResume.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/model/SeriesResumeTest.kt`

**Interfaces:**
- Produces: `data class SeriesResumeTarget(seasonNumber: Int, episodeNumber: Int)`, `data class SeriesSelection(seasonIndex: Int, episodeIndex: Int)`, `object SeriesResume { seriesKey(Channel): String?; seriesKeyOf(WatchHistoryEntry): String?; lastWatched(List<WatchHistoryEntry>, Channel): SeriesResumeTarget?; selection(List<SeasonEpisodes>, SeriesResumeTarget?): SeriesSelection }`.

- [ ] **Step 1: Write failing tests** for keys (`seriesId`, `series-`, `stalker-series-`), latest watched, other series ignored, selection and fallback 0/0.
- [ ] **Step 2: Implement** `SeriesResume`.
- [ ] **Step 3: Verify tests pass.**
- [ ] **Step 4: Commit.**

### Task 3: Apply series resume in series screens

**Files:**
- Modify: `.../ui/im/ImDetailsScreen.kt` (`ImSeriesDetailScreen` adds `resumeTarget: SeriesResumeTarget? = null`; selects resumed season/episode after episodes load; `playFirst` plays selected episode; watch label uses selected episode; manual season selection resets to resume episode only on matching season)
- Modify: `.../ui/im/ImSeriesPanel.kt` (`ImSeriesSeasonsPanel` adds `resumeTarget: SeriesResumeTarget? = null`; after episodes load selects resume season/episode and opens episodes zone; `selectSeason` preserves resume episode; remove blind resets)
- Modify: `.../ui/im/ImBrowseScreen.kt` (TV side pane initializes `paneSeasonIndex`/`paneEpisodeIndex` from `SeriesResume.selection` for focused series; entering episodes preserves resume episode on resume season)
- Modify: `.../ui/im/ImApp.kt` (pass `resumeTarget = SeriesResume.lastWatched(ui.source.history, series)` to detail, quick panel, and browse screen)

**Interfaces:**
- Consumes: Task 2 types.

- [ ] **Step 1: Implement** screen wiring.
- [ ] **Step 2: Review D-pad transitions** (season change resets episode unless resume season; Watch Now plays selected/last watched episode; side pane selection).
- [ ] **Step 3: Commit.**

### Task 4: Player history model, panel and player wiring

**Files:**
- Create: `.../ui/player/PlayerHistory.kt`
- Modify: `.../ui/player/HistoryPanel.kt`
- Modify: `.../ui/player/PlayerScreen.kt`
- Modify: `android-native/app/src/main/res/values/strings_player.xml` and `values-ro/strings_player.xml`
- Test: `.../ui/player/PlayerHistoryTest.kt`

**Interfaces:**
- Produces: `data class PlayerHistoryItem(entry, channel, positionMs, durationMs)`, `object PlayerHistory { build(history, channels, positions, hidden, limit): List<PlayerHistoryItem> }`.
- `HistoryPanel(items, selectedIndex, currentChannelId, listState, resolvingId, notice, onSelect, onRemoveSelected, onClearAll, footerIndex, topActionIndex, modifier)`.

- [ ] **Step 1: Write failing `PlayerHistoryTest`.**
- [ ] **Step 2: Implement `PlayerHistory`** with grouping/dedup/hidden/limit/position attach.
- [ ] **Step 3: Update strings EN/RO** (`player_history_*`).
- [ ] **Step 4: Update `HistoryPanel`** to show kind badge, progress bar + time, resolving label, notice.
- [ ] **Step 5: Update `PlayerScreen`** history state to `PlayerHistory.build(...)`, remove LIVE-only guard in `openHistoryList`, resolve series entries in coroutine with notice/resolving state, selection uses entry listId; show history icon for all kinds.
- [ ] **Step 6: Verify tests pass; commit.**

### Task 5: Exit dialog with six actions + route navigation

**Files:**
- Modify: `.../ui/player/PlayerExitConfirmDialog.kt`
- Modify: `.../ui/player/PlayerScreen.kt` (add `onExitToRoute: (ImRoute) -> Unit = { onBack() }`; wire overlay callbacks; history callback opens history panel)
- Modify: `.../ui/im/ImApp.kt` (`exitPlayerTo(target)` + `onExitToRoute`)
- Modify: strings EN/RO (`player_exit_history`, reuse `im_menu_live/movies/series`)
- Test: `.../ui/player/PlayerExitActionsTest.kt` (pure model object with action order and activation mapping if extracted)

**Interfaces:**
- Produces: `PlayerExitAction` enum/model in `PlayerExitConfirmDialog.kt` or separate `PlayerExitActions.kt` with ordered actions `[STAY, HISTORY, LIVE, MOVIES, SERIES, EXIT]`; `PlayerExitConfirmDialog(..., onStay, onExit, onHistory, onOpenLive, onOpenMovies, onOpenSeries)`; 3×2 D-pad grid.

- [ ] **Step 1: Write failing test** for action order/grid traversal (pure helper).
- [ ] **Step 2: Implement** grid dialog with D-pad left/right/up/down and Back=Stay.
- [ ] **Step 3: Wire** PlayerScreen callbacks (`onHistory` closes dialog + opens history; route callbacks call `onExitToRoute`; Exit calls `onBack`).
- [ ] **Step 4: Implement `ImApp.exitPlayerTo`** clearing detail overlays/selected category and setting route; pass callback.
- [ ] **Step 5: Verify; commit.**

### Task 6: Series auto-resume in player

**Files:**
- Create: `.../ui/player/PlayerResume.kt`
- Modify: `.../ui/player/PlayerScreen.kt` (on READY: `PlayerResume.mode(channel.kind)`; AUTO seeks + plays + notice with no prompt; PROMPT keeps existing; NONE unchanged)
- Test: `.../ui/player/PlayerResumeTest.kt`

**Interfaces:**
- Produces: `enum class PlayerResumeMode { NONE, AUTO, PROMPT }`, `object PlayerResume { fun mode(kind: ChannelKind): PlayerResumeMode }`.

- [ ] **Step 1: Write failing test** for LIVE→NONE, SERIES→AUTO, VOD→PROMPT.
- [ ] **Step 2: Implement** helper and PlayerScreen branch.
- [ ] **Step 3: Verify; commit.**

### Task 7: Integration verification

- [ ] Push branch, run CI (`testDebugUnitTest assembleRelease --no-daemon`) and fix failures.
- [ ] Run Suricode scan and fix findings.
- [ ] Install branch APK on TV + phone and verify logs/screenshots (exit dialog actions, history panel all kinds, series resume to last episode).
