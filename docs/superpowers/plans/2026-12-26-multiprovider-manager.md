# Multi-Provider Manager (Stage 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn Jarvis IPTV's single-source storage into a multi-provider manager: several saved lists can be active, one is current, switching loads that provider's encrypted list, per-provider state is isolated, lists can be deactivated/renamed/refreshed, and existing data/backups migrate safely.

**Architecture:** Keep one `SourceConfig` loaded in `SourceState` at a time, but persist `activeListIds`, `currentListId`, and per-list maps for favorites, hidden groups, hidden channels, history, playback positions, reminders, group selections, and refresh timestamps. The repository owns provider data and migration; the view model coordinates settings migration, toasts, drafts, EPG timestamps, and auto-refresh; Compose gets a manager row with three actions + a Modify dialog and a provider pill selector on Live/Filme/Seriale/Favorite screens.

**Tech Stack:** Android native, Kotlin, Jetpack Compose, kotlinx.serialization, JUnit + kotlinx-coroutines-test, Media3 1.8.1, OkHttp 4.12.0.

**Spec:** `docs/superpowers/specs/2026-12-26-multiprovider-grupuri-subtitrari-dolby-design.md` (§8.1, §9, §10 decisions, §12 Stage G1 tests). This is plan 1 of 5; G2–G5 (groups dialog, hidden-channel screen/filtering, subtitles, Dolby) get separate plans after this ships. Only `hiddenChannelIds` storage/repository plumbing is included here as the shared per-provider foundation.

## Global Constraints

- Android native, Kotlin, Jetpack Compose, Media3/ExoPlayer `1.8.1`, OkHttp `4.12.0`, kotlinx.serialization; reuse ImColors/ImPill/dialog patterns; no new UI framework.
- No reference to the banned reference-player name anywhere in code, strings, logs, comments, commits, branches or PRs (check string patterns from local context only; do not write the name into files).
- **No local Gradle/kotlinc on Termux.** Validate only via GitHub CI (`.github/workflows/android-native.yml` runs `./gradlew testDebugUnitTest assembleRelease --no-daemon`). Never modify workflows. Work on `feat/multiprovider-grupuri-subtitrari-dolby`; never push directly to `main`; PR + merge only after CI is green. After every push run the Suricode routine (repo id `3a9ee681-2f78-41b1-b34b-7e636e47326f`: `start_scan`, wait until `expectedFinishAt`, `get_scan_status`, `get_scan_fixes`) and fix every `fix`/`rotate` finding.
- TV box (`MiTV-AFKR0`, `192.168.0.13:5555`): no injected input (`input keyevent`, taps), no `adb reboot`/`kill-server`, launch only with `am start -n com.jarvis.iptv/.MainActivity`, never install during active playback, leave no watchers/forwards. Phone `emulator-5554` is the user's real phone: no emulator size/density/input commands.
- D-pad operability (up/down/left/right/center/back) and touch support for every new dialog/row; Romanian UI copy in `values-ro`, English in `values`.
- Provider credentials stay encrypted; keep backward compatibility with existing `PersistedData`, `lists/<id>.enc` files, `AppSettings` JSON and `BackupPayload` v1.
- Use `edit`/`write` tools for file edits (no Python/sed rewriting files; Python only for read/review). Never stage the untracked `subagent-scan-2026-12-20.md`; do not touch other `jarvis-v36-i18n*` worktrees.
- **Testing exception:** because local Gradle/kotlinc is forbidden, every task writes its failing test first, commits test + implementation locally, and the red/green execution happens in the single GitHub CI gate in Task 10. Do not claim tests pass before CI output says so.

## Review Focus

1. **Failed provider switch/activation**: missing/corrupt list file must leave the previous `source`, `channels`, `currentListId`, `activeListIds`, draft and scoped state untouched and surface the error (tests in Tasks 3, 4, 7).
2. **Identical channel IDs across providers**: same numeric/string channel id in provider A and B must never share favorites, hidden groups/channels, history, playback positions, reminders or group selections (tests in Tasks 1, 3, 4, 6, 7).
3. **Modify on a non-current provider**: refresh/rename must not replace the current provider's loaded source/channels; a failed refresh must keep the old list file and metadata intact (tests in Task 5).
4. **Legacy migration idempotency**: old `PersistedData`, old `AppSettings`, and v1 backup migrate once to the current provider without duplicating lists/favorites/reminders on repeated hydrate/restore (tests in Tasks 1, 2, 3, 6, 7).
5. **Provider deletion cleanup**: deleting a list must remove its file, per-list maps, history/positions, group selections, timestamps, reminders and scheduled notifications; current switches to the next active in order or ends in empty-source state; last active deactivation is refused (tests in Tasks 1, 3, 4, 7).

## File Structure

- Modify `android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt` — add `WatchHistoryEntry.listId`.
- Modify `data/model/PlaybackPositions.kt` — list-scoped positions (`listId` key).
- Modify `data/model/WatchHistory.kt` — list-scoped history (`listId` key, `forList`).
- Modify `data/settings/AppSettings.kt` — `GroupSelection`, per-list selection/reminder/timestamp helpers, `migrateForProvider`, `withoutProvider`, `retainProviders`.
- Modify `data/storage/SourceStorage.kt` — extend `PersistedData` and add per-provider save methods.
- Modify `data/storage/EncryptedSourceStorage.kt` — encrypted storage keys/envelopes for active/current and per-list maps.
- Modify `data/repository/SourceRepository.kt` — migration, provider-scoped internal state, lifecycle ops, Modify ops, backup/restore v2.
- Modify `data/backup/BackupCodec.kt` — `BackupPayload` v2 fields.
- Modify `ui/JarvisViewModel.kt` — settings migration, provider actions, auto-refresh maps, reminders/drafts, suspend Modify helpers.
- Modify `ui/im/ImSettingsPanes.kt` — current-provider reminders/timestamps/diagnostics.
- Modify `ui/im/ImApp.kt` — per-provider group selection + selector callback wiring.
- Modify `ui/im/ImPlaylistsScreen.kt` — active badges, three-button rows, Modify dialog.
- Create `ui/im/ImProviderSelector.kt` — shared provider pill row with loading indicator.
- Modify `ui/im/ImLiveTvScreen.kt`, `ui/im/ImBrowseScreen.kt` — provider selector focus zone + rendering.
- Modify `res/values/strings_im.xml`, `res/values-ro/strings_im.xml` — EN/RO manager/dialog strings.
- Tests: `data/model/PlaybackPositionsTest.kt`, `data/model/WatchHistoryTest.kt`, `data/settings/AppSettingsTest.kt`, `data/storage/EncryptedSourceStorageTest.kt`, `data/repository/SourceRepositoryTest.kt`, `data/backup/BackupCodecTest.kt`, `ui/JarvisViewModelTest.kt` (+FakeStorage updates).

---

### Task 1: Per-Provider Data Model and Settings Helpers

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/model/Models.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/data/model/PlaybackPositions.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/data/model/WatchHistory.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/data/settings/AppSettings.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/model/PlaybackPositionsTest.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/model/WatchHistoryTest.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/settings/AppSettingsTest.kt`

**Interfaces:**
- Consumes: existing `Channel`, `ChannelKind`, `AppSettings`, `EpgReminder`.
- Produces:
  - `PlaybackPositionEntry(val channelId: String, val positionMs: Long, val updatedAt: Long, val listId: String? = null)`
  - `PlaybackPositions.record(existing, channelId, positionMs, updatedAt, listId: String? = null)`, `.positionFor(existing, channelId, listId: String? = null)`, `.clear(existing, channelId, listId: String? = null)`, `.forList(existing, listId: String?): List<PlaybackPositionEntry>`
  - `WatchHistoryEntry(..., val listId: String? = null)`
  - `WatchHistory.record(existing, channel, watchedAt, listId: String? = null)`, `.forList(existing, listId: String?): List<WatchHistoryEntry>`
  - `@Serializable data class GroupSelection(val live: String = "", val movies: String = "", val series: String = "")`
  - `EpgReminder(..., val listId: String? = null)` with `EpgReminder.idFor(listId: String?, channelId: String, startMs: Long): String = "${listId.orEmpty()}|$channelId|$startMs"`
  - `AppSettings` new fields: `groupSelections: Map<String, GroupSelection> = emptyMap()`, `lastPlaylistRefreshByList: Map<String, Long> = emptyMap()`, `lastEpgRefreshBySource: Map<String, Long> = emptyMap()`
  - Methods: `hasReminder(listId, channelId, startMs)`, `remindersFor(listId)`, `groupSelectionFor(listId)`, `withGroupSelection(listId, selection)`, `lastPlaylistRefreshFor(listId)`, `lastEpgRefreshFor(sourceId)`, `migrateForProvider(listId, sourceId)`, `withoutProvider(listId, sourceId)`, `retainProviders(listIds, sourceIds)`.

- [ ] **Step 1: Write failing tests** (add to existing test classes; update existing `EpgReminder.idFor` / `hasReminder` calls to pass `listId = null` or `"A"`):
  - `PlaybackPositionsTest.playbackPositionsAreIsolatedByListId`: same `channelId = "same"` recorded for lists `A` and `B`; `positionFor(..., "A")` returns A's value, `clear(..., "A")` removes only A, `forList(..., "B")` returns only B.
  - `WatchHistoryTest.historyIsIsolatedByListId`: same channel id watched under `A` then `B`; both entries kept, `forList("A")` returns A's entry; re-watching under `A` updates only A.
  - `AppSettingsTest.providerReminderIsolationAndCleanup`: two reminders same channel/start for `A` and `B`; both `hasReminder` true; `remindersFor("A")` only A; `withoutProvider("A", "src-a")` keeps B's reminder and removes A's; `hasReminder("A", ...)` false.
  - `AppSettingsTest.legacySettingsMigrateIdempotentlyToCurrentProvider`:
    ```kotlin
    val legacy = AppSettings(
        liveGroup = "News", moviesGroup = "Films", seriesGroup = "Shows",
        lastPlaylistRefreshAtMs = 111L, lastEpgRefreshAtMs = 222L,
        reminders = listOf(EpgReminder("ch1|5000", "ch1", "One", "Film", 5000L)),
    )
    val migrated = legacy.migrateForProvider("A", "src-a")
    assertEquals(GroupSelection("News", "Films", "Shows"), migrated.groupSelections["A"])
    assertEquals(111L, migrated.lastPlaylistRefreshFor("A"))
    assertEquals(222L, migrated.lastEpgRefreshFor("src-a"))
    val reminder = migrated.reminders.single()
    assertEquals("A", reminder.listId)
    assertEquals(EpgReminder.idFor("A", "ch1", 5000L), reminder.id)
    assertEquals(migrated, migrated.migrateForProvider("A", "src-a"))
    assertEquals(GroupSelection(), migrated.migrateForProvider("B", "src-b").groupSelectionFor("B"))
    ```
  - `AppSettingsTest.fallbackAndRetention`: legacy `AppSettings(liveGroup="News", lastPlaylistRefreshAtMs=50L, lastEpgRefreshAtMs=70L)` returns legacy values from `groupSelectionFor("A")`, `lastPlaylistRefreshFor("A")`, `lastEpgRefreshFor("src")` while maps are empty; after a map/entry exists for `A`, missing `B` returns blank/`0L`; `retainProviders(setOf("A"), setOf("src-a"))` drops maps/reminders for unknown lists/sources.

- [ ] **Step 2: Implement model keying.** Add `listId` at the end of both entry data classes (default `null`). `record` replaces entries matching both `listId` and `channelId`; `positionFor`/`clear` match both; add `forList` filters. `WatchHistory.record` sets `listId` on the new entry and dedupes on `(listId, channelId)`.

- [ ] **Step 3: Implement settings helpers in `AppSettings.kt`.**
  - `hasReminder` compares ids via `EpgReminder.idFor(listId, channelId, startMs)`; `withReminder` keeps existing toggle/sort/cap behavior.
  - `groupSelectionFor`: `groupSelections[listId] ?: if (groupSelections.isEmpty()) GroupSelection(liveGroup, moviesGroup, seriesGroup) else GroupSelection()`.
  - `withGroupSelection`: `listId == null` updates legacy fields, else writes `groupSelections + (listId to selection)`.
  - `lastPlaylistRefreshFor` / `lastEpgRefreshFor`: map entry, else legacy field only while the respective map is empty, else `0L`.
  - `migrateForProvider`: when `listId != null`, add `GroupSelection(liveGroup, moviesGroup, seriesGroup)` if non-blank and absent, add `lastPlaylistRefreshAtMs` if `> 0` and absent, rewrite reminders with `listId == null` to `copy(listId = listId, id = idFor(listId, channelId, startMs))` and `distinctBy { it.id }`; when `sourceId != null`, add `lastEpgRefreshAtMs` if `> 0` and absent. Return `this` when nothing changes.
  - `withoutProvider`: remove reminder `listId == listId`, `groupSelections - listId`, `lastPlaylistRefreshByList - listId`, and `lastEpgRefreshBySource - sourceId` when non-null.
  - `retainProviders`: filter those maps/reminders to given ids/sourceIds.

- [ ] **Step 4: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/model android-native/app/src/main/java/com/jarvis/iptv/data/settings/AppSettings.kt android-native/app/src/test/java/com/jarvis/iptv/data/model android-native/app/src/test/java/com/jarvis/iptv/data/settings/AppSettingsTest.kt
  git commit -m "feat(data): scope positions, history, settings and reminders per provider"
  ```

---

### Task 2: Storage Schema for Active Providers and Per-Provider Maps

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/storage/SourceStorage.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/data/storage/EncryptedSourceStorage.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt`
- Test fakes compile fix: `app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`, `app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- Consumes: model/settings from Task 1.
- Produces:
  - `PersistedData` adds (defaults, at end): `activeListIds: Set<String> = emptySet()`, `currentListId: String? = null`, `favoritesByList: Map<String, Set<String>> = emptyMap()`, `hiddenGroupsByList: Map<String, ProviderGroups> = emptyMap()`, `hiddenChannelsByList: Map<String, Set<String>> = emptyMap()`.
  - `SourceStorage` adds:
    - `suspend fun saveActiveState(activeListIds: Set<String>, currentListId: String?)`
    - `suspend fun saveFavoritesByList(favorites: Map<String, Set<String>>)`
    - `suspend fun saveHiddenGroupsByList(groups: Map<String, ProviderGroups>)`
    - `suspend fun saveHiddenChannelsByList(hidden: Map<String, Set<String>>)`
  - Keep existing legacy `favorites`/`hiddenGroups` fields and `saveFavorites(Set<String>)`/`saveHiddenGroups(ProviderGroups)` methods for old-key compatibility.

- [ ] **Step 1: Write failing storage tests.**
  - `EncryptedSourceStorageTest.activeAndPerProviderStateRoundTripEncrypted`: call new save methods with `activeListIds = setOf("list-a","list-b")`, `currentListId = "list-b"`, favorites `list-a -> {"fav-a"}`, hidden groups `list-a -> ProviderGroups(live = listOf("News"))`, hidden channels `list-b -> {"chan-1"}`; reload with new storage instance; assert exact equality. Assert raw `prefs.values.values.joinToString("\n")` does not contain `"fav-a"` or `"chan-1"` (encrypted).
  - `EncryptedSourceStorageTest.legacyFavoritesAndHiddenGroupsStillReadable`: save with legacy `saveFavorites(setOf("old"))` and `saveHiddenGroups(ProviderGroups(live = listOf("Old")))`; `loadAll()` returns legacy `favorites`/`hiddenGroups` populated and new maps empty.
  - `EncryptedSourceStorageTest.activeStateEmptyClearsKey`: after saving non-empty state, `saveActiveState(emptySet(), null)` then reload gives `activeListIds` empty and `currentListId == null`.

- [ ] **Step 2: Extend `PersistedData` and `SourceStorage`** with the fields/methods above.

- [ ] **Step 3: Implement in `EncryptedSourceStorage`.**
  - Add private `@Serializable data class ActiveStateEnvelope(val activeListIds: Set<String> = emptySet(), val currentListId: String? = null)`.
  - New encrypted keys via `readPref`/`encryptToBase64`: `KEY_ACTIVE_STATE = "jarvis.active.state.v1"`, `KEY_FAVORITES_BY_LIST = "jarvis.favorites.byList.v1"`, `KEY_HIDDEN_GROUPS_BY_LIST = "jarvis.hiddenGroups.byList.v1"`, `KEY_HIDDEN_CHANNELS_BY_LIST = "jarvis.hiddenChannels.byList.v1"`.
  - `saveActiveState` removes the key when set empty and current null; otherwise writes envelope. Maps use `MapSerializer(String.serializer(), SetSerializer(String.serializer()))` / `MapSerializer(String.serializer(), ProviderGroups.serializer())`.
  - `loadAll` reads new keys with empty defaults plus existing legacy keys, and fills new `PersistedData` fields.

- [ ] **Step 4: Update test fakes** in `SourceRepositoryTest.kt` and `JarvisViewModelTest.kt` to implement the four new methods and record/copy into `data` (add mutable lists/fields: `savedActiveStates`, `savedFavoritesByList`, `savedHiddenGroupsByList`, `savedHiddenChannelsByList`; use names consistently in later tests). Do not add these calls to `SourceRepositoryTest.FakeStorage.order` yet (existing `loadM3uUrlSuccessPersistsAndClearsError` expects `["channels","source"]`).

- [ ] **Step 5: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/storage android-native/app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt
  git commit -m "feat(storage): persist active providers and per-provider state maps"
  ```

---

### Task 3: Repository Hydration, Migration, and Provider-Scoped State

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 1 models/helpers, Task 2 storage methods.
- Produces:
  - `SourceState` adds `activeListIds: Set<String> = emptySet()`, `currentListId: String? = null`, `hiddenChannelIds: Set<String> = emptySet()`, and computed `val activeProviders: List<SavedList> get() = savedLists.filter { it.id in activeListIds }`.
  - Repository public methods existing signatures preserved plus `fun toggleHiddenChannel(id: String)`, `fun isChannelHidden(id: String): Boolean`.
  - Internal state holds full maps/entries for all providers; `state` exposes only current provider's `favorites`, `hiddenGroups`, `hiddenChannelIds`, `history`, `playbackPositions` (or legacy values/`listId == null` entries when `currentListId == null`).

- [ ] **Step 1: Write failing repository tests** (using `FakeStorage` with new storage fields):
  - `hydrateMigratesLegacySourceStateOnceAndIsIdempotent`: initial legacy `PersistedData(source = xtreamSource, channels = listOf(Channel("same", "One", kind = LIVE)), favorites = setOf("same"), draft = FormDraft(listName = "Legacy"), hiddenGroups = ProviderGroups(live = listOf("News")), history = listOf(WatchHistoryEntry("same", 1000L, "One", LIVE)), playbackPositions = listOf(PlaybackPositionEntry("same", 5000L, 2000L)))`. After `hydrate()`: one `SavedList` named `"Legacy"` with `source == xtreamSource`, `activeListIds == setOf(list.id)`, `currentListId == list.id`, favorites `{"same"}`, hidden live `["News"]`, history/playback single entries with `listId == list.id`, `storage.data.favoritesByList[list.id] == setOf("same")`, legacy `storage.data.favorites` empty, list file saved. Construct a second repository on the same storage and hydrate: same list id, still one saved list, active/current unchanged, no duplicate writes of list files (compare `listChannelWrites.size` before/after or saved lists count).
  - `hydrateMatchesExistingSavedListForCurrentSource`: legacy PersistedData with `savedLists = listOf(list)` where `list.source == xtreamSource`, source/channels and legacy favorites present; hydrate keeps single list, sets `currentListId = list.id`, puts favorites under `list.id`, does not add a new list.
  - `hydrateRestoresPersistedActiveProvidersAndFiltersVisibleState`: new-format PersistedData with lists A/B, active `{A,B}`, current `B`, `source = B.source`, `channels = B channels`, favoritesByList `{A:{"a-fav"}, B:{"b-fav"}}`, hidden groups/channels only for A vs B, history/playback entries with same channel id for A and B. Assert state favorites/hidden/history/playback are B's, `activeProviders.map{it.id} == listOf(A.id,B.id)` (order from `savedLists`), `hiddenChannelIds` is B's set.
  - `sameIdsStayIsolatedAcrossProviderScopedMutations`: same hydrated two-provider setup current B; call `toggleFavorite("same")`, `toggleGroupHidden(LIVE, "News")`, `setHiddenGroups(VOD, listOf("Films"))`, `toggleHiddenChannel("same")`, `recordWatch(channel("same", name = "B"))`, `recordPlaybackPosition("same", 9000L)`, `advanceUntilIdle()`. Assert storage maps for A unchanged, B has its own changes, history/playback contain distinct A and B entries with same `channelId`, state exposes only B.
  - Update/rename `clearSource` test: after hydration from legacy source, `clearSource()` sets `source = null`, channels empty, `activeListIds` empty, `currentListId = null`, visible favorites/hidden/history/playback empty, but saved list + `favoritesByList[list.id]` remain in storage and `clearCount == 1`.
  - Existing tests `toggleFavoritePersists`, `toggleGroupHiddenPersistsAndHydrates`, `recordWatchPrependsDedupesPersistsAndClears`, `playbackPositionsPersistUpdateClearAndHydrate` run with no source/provider (`currentListId == null`): keep them passing by preserving legacy-field persistence for the null-provider case (and `loadAll` legacy values visible when current null).

- [ ] **Step 2: Implement hydration/migration and scoped state.**
  - Add private full state fields: `favoritesByList`, `hiddenGroupsByList`, `hiddenChannelsByList`, `activeListIds`, `currentListId`, `historyAll`, `playbackAll`, plus legacy `legacyFavorites`, `legacyHiddenGroups`. Keep them consistent under synchronous updates and `sourceMutex` for provider transitions.
  - Hydrate normalization/migration (idempotent, persist only when changed):
    1. Filter `activeListIds` to ids present in `savedLists`; validate `currentListId` belongs to active + saved lists and matches a non-null source.
    2. If `source != null && channels.isNotEmpty()` and no saved list matches `source.sourceId`, create `SavedList(id = newListId(), name = draft.listName.trim().ifEmpty { nextAutoListName(savedLists) }, source = source, channelCount = channels.size, createdAt = now, updatedAt = now)`, save its list file via `storage.saveListChannels`, append to lists and `storage.saveSavedLists`.
    3. If a matching saved list exists and `currentListId == null`/not active (legacy state), set `currentListId = match.id` and `activeListIds = activeListIds + match.id` (for an old single-source state with empty active set this yields `{match.id}`).
    4. Assign legacy `favorites`/`hiddenGroups` to `currentListId` only when that list has no map entry yet; assign `historyAll`/`playbackAll` entries with `listId == null` to `currentListId` when non-null. Leave legacy values as the visible state only when `currentListId == null`.
    5. Persist normalized data: `saveSavedLists` if lists changed, `saveListChannels` for created list, `saveActiveState`, `saveFavoritesByList`, `saveHiddenGroupsByList`, `saveHiddenChannelsByList`, `saveHistory(historyAll)`, `savePlaybackPositions(playbackAll)`; clear legacy keys (`saveFavorites(emptySet())`, `saveHiddenGroups(ProviderGroups())`) once legacy data was attached to a provider so re-hydration does not re-apply it.
  - Add helper applying current provider view into `_state` (source/channels/providerGroups passed separately or retained): favorites/hidden/hiddenChannel from maps for `currentListId`, history/playback `forList(currentListId)`; when null use legacy favorites/hidden and `forList(null)`.
  - Scope mutations: `toggleFavorite`/`isFavorite`, `toggleGroupHidden`/`setHiddenGroups`, `toggleHiddenChannel`/`isChannelHidden`, `recordWatch`/`clearHistory`, `playbackPosition`/`recordPlaybackPosition`/`clearPlaybackPosition` read `currentListId`; update map/entry with that listId, update `_state`, then persist full map/list (`saveFavoritesByList`, `saveHiddenGroupsByList`, `saveHiddenChannelsByList`, `saveHistory(historyAll)`, `savePlaybackPositions(playbackAll)`). For `currentListId == null`, keep existing legacy save calls (`saveFavorites`, `saveHiddenGroups`) and `listId = null` entries.
  - Update `clearSource()` to clear current source/channels and set `activeListIds = emptySet()`, `currentListId = null` (persisting `saveActiveState` + `clearSourceAndChannels`), preserving all saved lists and per-provider maps; refresh visible state.

- [ ] **Step 3: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt
  git commit -m "feat(repository): hydrate and isolate per-provider state with legacy migration"
  ```

---

### Task 4: Repository Provider Lifecycle (Activate, Deactivate, Switch, Import, Delete)

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 2 storage methods, Task 3 internal maps/scoped state.
- Produces (public suspend functions on `SourceRepository`):
  - `activateSavedList(id: String): Result<Unit>` (multi-active semantics)
  - `deactivateSavedList(id: String): Result<Unit>`
  - `selectProvider(id: String): Result<Unit>`
  - existing `deleteSavedList(id: String): Result<Unit>`, `saveCurrentList(name: String?): Result<Unit>`, `persistLoad` via `loadM3uUrl`/`loadM3uRaw`/`loadXtream`/`loadStalker`.
  - Internal private `saveListEntry(...)` returns both updated list and saved `SavedList` (e.g. private data class `SavedListWrite(val lists: List<SavedList>, val list: SavedList)`) so callers know the id/source to activate.

- [ ] **Step 1: Write failing lifecycle tests.**
  - `activateKeepsOtherProvidersActiveAndSelectsAlreadyActiveWithoutReload`: load A then B (`active == {A,B}`, current B). `activateSavedList(A.id)` success -> current A, active still `{A,B}`, state channels A, storage active state updated. Calling `activateSavedList(A.id)` again succeeds and does not add duplicate ids or rewrite list file unnecessarily.
  - `activateLoadFailureRollsBackNewActivation`: load A; create saved list B in `savedLists` without file (`storage.listFiles.remove(B.id)`); `activateSavedList(B.id)` fails; active remains only A, current A, source/channels unchanged, storage active state unchanged.
  - `deactivateRefusesLastActiveAndSwitchesToNextInOrder`: load A then B active current B; `deactivateSavedList(B.id)` succeeds -> active `{A}`, current A, state channels A, B's favorites/history/map data remain stored. `deactivateSavedList(A.id)` fails with message `"Trebuie să rămână cel puțin un provider activ."`, active still `{A}`, current A, source unchanged. Deactivating an existing inactive list returns success no-op; missing id fails.
  - `selectProviderLoadsChannelsRollsBackAndRejectsInactive`: two active lists A/B, current B; `selectProvider(A.id)` success -> current A, channels/source A, filtered state A, active unchanged. Corrupt/missing A file: save B current, remove A file, `selectProvider(A.id)` fails -> current remains B, source/channels B, active unchanged, loading false. Add inactive list C -> `selectProvider(C.id)` fails with message `"Providerul selectat nu este activ."`; selecting current id succeeds no-op.
  - `persistLoadActivatesNewListWithoutDeactivatingExisting`: load A then B -> active `{A.id,B.id}`, current B, savedLists 2, channels B.
  - `saveCurrentListMakesSavedListActiveAndCurrent`: load A, then `saveCurrentList("Copy")`; savedLists names `["A","Copy"]`; `Copy` source id differs (cloned sourceId), active contains A + Copy, current is Copy, `state.source == copy.source`, list file exists for Copy, storage active state current Copy; then `saveCurrentList(oldName)` keeps A's id, updates A's source to a fresh unique sourceId (because Copy already uses the previous state sourceId), keeps two distinct sourceIds and current A; deleting Copy leaves A current with non-null source.
  - `deleteSavedListCleansProviderDataAndSelectsRemaining`: new-format setup A/B active/current B with distinct favorites/hidden/history/playback; delete A -> list/file/data for A removed from maps/history/playback and `storage.deletedListIds`, active `{B}`, current B, state shows B data. Delete B -> savedLists empty, active empty, current null, source/channels null/empty, storage maps/entries empty, `clearCount` incremented.
  - `sameChannelIdsStayIsolatedWhenSwitchingProviders` (duplicate of task-3 setup but exercising `selectProvider`): toggle favorite/hidden/history/position for "same" under A, switch B -> not favorite, no history; toggle under B -> separate; switch A -> A's own state intact; switch B -> B's own.
  - Update `activateAndDeleteSavedListsUpdatesActiveSource`: after A then B, activating A and deleting A now switches to B (not null); deleting B yields null/empty.

- [ ] **Step 2: Implement lifecycle.**
  - Add helper `private suspend fun loadListForSwitch(list: SavedList): StoredChannels?` (loads `storage.loadListChannels`, rejects missing/empty with existing messages). Provider switch updates state via scoped helper: `currentListId`, source, channels, providerGroups, favorites/hidden/hiddenChannels/history/playback; persists `saveActiveState`, and `saveChannels`/`saveSource` for the current provider. Do not write draft here (VM owns draft sync).
  - `activateSavedList`: require list exists; if `id == currentListId` return success; if not active load list file first (while keeping previous state, set `loading=true/error=null` only around read? keep previous source visible), rollback nothing on failure; on success add to `activeListIds` if absent, set current, scope state, save active/channels/source, `loading=false`. On failure set loading false/error untouched or message; return failure.
  - `deactivateSavedList`: list missing -> failure existing message; if not active -> success; if active and `activeListIds.size == 1` -> failure `AppMessages.t("At least one active provider must remain.", "Trebuie să rămână cel puțin un provider activ.")`; if id != current -> update/save active set, state activeListIds; if id == current -> determine remaining active in `savedLists` order with lists still present, load first candidate; on load success update active/current/source/channels/state and persist; on failure rollback (active/current/state unchanged) and return failure. Do not delete data.
  - `selectProvider`: if id not in active -> failure `AppMessages.t("The selected provider is not active.", "Providerul selectat nu este activ.")`; if id == current -> success; else load candidate, set current/source/channels/scoped state, save active/channels/source; on failure keep previous current/source/channels and loading false, return failure.
  - `saveListEntry`: keep clone logic and extend it: when creating a new list whose `source.sourceId` is already used by any existing list, clone source with a new sourceId; when updating a name-matched list whose incoming `source.sourceId` is used by a *different* list id, clone source with a new sourceId for the matched list too (preserve matched id/createdAt). Return `SavedListWrite`; callers (`persistLoad`, `saveCurrentList`) use `saved.source` as the loaded/current source so `state.source.sourceId == current list sourceId` always holds and no two lists share a sourceId. In `persistLoad` and `saveCurrentList`, after saving: set `savedLists`, `activeListIds + saved.id`, `currentListId = saved.id`, use `saved.source` as state/storage source (`saveChannels(saved.source, channels, groups)`, `saveSource(saved.source)`), refresh scoped view for `saved.id`, persist active state. `saveCurrentList` failure without active source unchanged. Existing `saveCurrentListStoresActiveSourceWithoutNetwork` (saving `Copia`, then updating name `local`) must keep two distinct sourceIds, keep `Local` id and keep source non-null after deleting `Copia`.
  - `deleteSavedList`: remove from savedLists, delete list file, remove id from all maps, filter history/playback entries with `listId != id`, persist maps/history/playback; remove from active ids; if deleted was current: pick first remaining active in order and load; if none readable/active clear source/channels, current null, visible state; if deleted not current keep current; if last list deleted behavior empty source; persist savedLists/active/state and clear active source/channels keys when current null. Use `saveFavoritesByList`/`saveHiddenGroupsByList`/`saveHiddenChannelsByList` even when maps empty.

- [ ] **Step 3: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt
  git commit -m "feat(repository): support multiple active providers, switching and cleanup"
  ```

---

### Task 5: Repository Modify List (Rename + Refresh Saved List)

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Consumes: Task 4 lifecycle helpers and `SavedListWrite`.
- Produces:
  - `suspend fun renameSavedList(id: String, newName: String): Result<Unit>`
  - `suspend fun refreshSavedList(id: String): Result<Unit>`
  - Private `suspend fun loadSource(source: SourceConfig): LoadedSource` extracted from `refreshActive` (same M3U/Xtream/Stalker messages, Stalker portal/mac normalization and empty checks); `refreshActive()` delegates to locked current list when `currentListId != null`, retains old current-source fallback otherwise.

- [ ] **Step 1: Write failing tests.**
  - `renameSavedListKeepsIdentityStateAndRejectsDuplicates`:
    - load A/B, activate A (current A), add favorite/hidden state; rename A `"  Renamed  "` -> savedLists keeps order, id/source/channelCount/active/current unchanged, name `"Renamed"`, favorites still under A.id, storage savedLists updated.
    - rename B to `"renamed"` (case-insensitive duplicate) fails, state unchanged; rename A to blank fails; rename A to 61 chars fails; rename missing fails.
  - `refreshSavedListUpdatesOnlyTargetAndKeepsOldOnFailure`:
    - load A/B (current B, B channels = 2). Change `FakeM3u.content` to 3 channels; `repo.refreshSavedList(A.id)` succeeds -> A.channelCount 3, `storage.listFiles[A.id]` has 3 channels, `savedLists` A updated; `state.source`/`state.channels` remain B's 2 channels; `storage.savedChannels` does not record B replacement.
    - Set `FakeM3u.error = IllegalStateException("network down")`; refresh A fails; A.channelCount/file still 3 (old intact), failure message `"network down"`, state channels still B.
    - Add an `M3uFile` saved list and make it current/saved; `refreshSavedList(id)` fails with existing local-file message `"Listele din fișier local nu pot fi actualizate automat."` and makes zero network calls.
  - Keep `refreshActiveReloadsM3uAndUpdatesSavedList` passing; optionally add assertion that current list id remains same after refresh.

- [ ] **Step 2: Implement rename.**
  - Lock `sourceMutex`; find list or fail `"The saved list does not exist."` / `"Lista salvată nu există."`; trim name; reject blank (`"The list name cannot be empty."` / `"Numele listei nu poate fi gol."`), reject length > 60 (`"The list name is too long (maximum 60 characters)."` / `"Numele listei este prea lung (maximum 60 de caractere)."`), reject other list with `trim().equals(name, ignoreCase = true)` (`"A list with this name already exists."` / `"Există deja o listă cu acest nume."`); if unchanged return success; copy name, saveSavedLists, update state.savedLists.

- [ ] **Step 3: Implement refresh.**
  - Extract `loadSource(source)` from `refreshActive` body. `refreshSavedList(id)` locks `sourceMutex`; find list; if `source is SourceConfig.M3uFile` fail existing message; set `loading=true,error=null`; `loadSource(list.source)`; create `updatedList = list.copy(source = loaded.source, channelCount = loaded.channels.size, updatedAt = now)`; `saveListChannels(updatedList, loaded.channels, loaded.groups)`; save updated `savedLists`; if `id == currentListId` also `saveChannels`/`saveSource` and update `state.source/channels/providerGroups`; update `state.savedLists`, loading false, error null. On failure set loading false, error message, leave list file/saved list/current state unchanged; return failure.
  - `refreshActive()` when `currentListId != null` calls the same locked internal refresh for that id; fallback existing source path can call `loadSource` and keep old logic if no current list.

- [ ] **Step 4: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt
  git commit -m "feat(repository): rename and refresh saved lists from Modify"
  ```

---

### Task 6: Backup Format v2 and v1 Restore Migration

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/data/backup/BackupCodec.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/backup/BackupCodecTest.kt`
- Test: `app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Consumes: Tasks 1–5.
- Produces:
  - `BackupPayload` keeps `formatVersion: Int = 1` default plus fields: `activeListIds: Set<String> = emptySet()`, `currentListId: String? = null`, `favoritesByList: Map<String, Set<String>> = emptyMap()`, `hiddenGroupsByList: Map<String, ProviderGroups> = emptyMap()`, `hiddenChannelsByList: Map<String, Set<String>> = emptyMap()`.
  - `SourceRepository.buildBackup(settings)` emits `formatVersion = 2` and sanitized settings; `restoreBackup(payload)` accepts v1/v2 and persists canonical v2 storage.

- [ ] **Step 1: Write failing backup tests.**
  - Update `BackupCodecTest.encodeDecodeRoundTrip` payload with `formatVersion = 2`, saved list file, active/current ids, per-list favorites/hidden maps, history/playback `listId`, settings maps/reminders; assert decoded payload equals original and `formatVersion == 2`.
  - Add `BackupCodecTest.v1PayloadStillDecodes`: construct `BackupPayload(formatVersion = 1, ...)` with `source`, channels, `favorites`, `hiddenGroups`, history/playback entries with no `listId`, saved list entries; encode/decode returns equal payload with `formatVersion == 1`.
  - Add `SourceRepositoryTest.backupV2RoundTripsMultipleProvidersAndFiltersUnknownState`: start from two-provider new-format setup A/B active current B with per-provider favorites/hidden/hiddenChannels/history/playback; build backup with settings containing entries for ghost list/source; assert `payload.formatVersion == 2`, active/current, maps only A/B (no ghost), history/playback both providers, `payload.settings` has ghost group selection/timestamp/reminder removed. Restore into fresh repo: active/current/savedLists/channels B and list files match; `selectProvider(A.id)` exposes A's favorites/hidden/history/playback; `selectProvider(B.id)` exposes B's.
  - Add `SourceRepositoryTest.restoreV1BackupMigratesToCurrentProvider`: construct `BackupPayload(formatVersion = 1, source = xtreamSource, channels = listOf(channel("same")), favorites = setOf("same"), hiddenGroups = ProviderGroups(live = listOf("News")), savedLists = emptyList(), history = listOf(WatchHistoryEntry("same", 1000L, "One", LIVE)), playbackPositions = listOf(PlaybackPositionEntry("same", 5000L, 2000L)))`; `target.restoreBackup(payload)` succeeds -> one saved list created for source, `activeListIds == setOf(list.id)`, `currentListId == list.id`, state favorites/hidden applied, history/playback entries assigned `list.id`, `targetStorage.data.favoritesByList[list.id] == setOf("same")`, list file saved. Also test legacy payload whose `savedLists` already has matching source uses that list id instead of creating a second.

- [ ] **Step 2: Extend `BackupPayload`** with fields above; default version remains 1 for decoding old files; no crypto/header change (`JRVB1` stays). Ensure `BackupCodec` encode/decode unchanged otherwise.

- [ ] **Step 3: Update `buildBackup` and `restoreBackup`.**
  - `buildBackup`: existing list entries logic unchanged; `existingIds = savedLists.map { it.id }.toSet()`, `sourceIds = savedLists.map { it.source.sourceId }.toSet()`; `sanitizedSettings = settings.retainProviders(existingIds, sourceIds)`; build `BackupPayload(formatVersion = 2, source = state.source, channels = state.channels, favorites = state.favorites, providerGroups = state.providerGroups, savedLists = entries, hiddenGroups = state.hiddenGroups, history = historyAll.filter { it.listId in existingIds }, playbackPositions = playbackAll.filter { it.listId in existingIds }, settings = sanitizedSettings, activeListIds = state.activeListIds, currentListId = state.currentListId, favoritesByList = favoritesByList.filterKeys { it in existingIds }, hiddenGroupsByList = hiddenGroupsByList.filterKeys { it in existingIds }, hiddenChannelsByList = hiddenChannelsByList.filterKeys { it in existingIds })`. Keep legacy `favorites`/`hiddenGroups` mirrors populated from current provider.
  - `restoreBackup` under `sourceMutex`: if `payload.formatVersion >= 2`, take lists/maps/active/current/history/playback from payload; filter active ids to saved lists; resolve `currentListId` (must be active + saved; fallback to list matching `payload.source.sourceId` if needed). If `payload.formatVersion < 2`, run the same migration rules as hydrate in-memory: if source+channels and no saved list matches sourceId, create a saved list (name `nextAutoListName(lists)`, now timestamps, channelCount) and add to lists; set active `{id}`/current `id`; assign `payload.favorites`/`payload.hiddenGroups` to `favoritesByList[id]`/`hiddenGroupsByList[id]`; rewrite history/playback entries with null `listId` to `id`; hiddenChannels map empty.
  - Persist canonical state: save/clear source+channels (if payload.source != null saveSource + saveChannels(payload.source, payload.channels, payload.providerGroups), else saveSource(null)+clearSourceAndChannels()), save each saved list channel file, saveSavedLists, saveActiveState, saveFavoritesByList, saveHiddenGroupsByList, saveHiddenChannelsByList, saveHistory(full entries), savePlaybackPositions(full entries); clear legacy fields (`saveFavorites(emptySet())`, `saveHiddenGroups(ProviderGroups())`) when a current provider was resolved. Set internal maps/entries/current and update `_state` with filtered current view, hydrated unchanged.

- [ ] **Step 4: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/data/backup/BackupCodec.kt android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt android-native/app/src/test/java/com/jarvis/iptv/data/backup/BackupCodecTest.kt android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt
  git commit -m "feat(backup): add per-provider backup v2 and migrate v1 restores"
  ```

---

### Task 7: ViewModel, Settings Panes, and Group Selection Wiring

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImSettingsPanes.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImLiveTvScreen.kt` (reminder call only)
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImApp.kt` (group selection + playlist name current list)
- Test: `app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- Consumes: repository methods from Tasks 3–6, settings helpers from Task 1.
- Produces:
  - `JarvisViewModel` new methods: `fun selectProvider(id: String)`, `fun deactivateSavedList(id: String)`, `suspend fun renameSavedList(id: String, newName: String): Result<Unit>`, `suspend fun refreshSavedList(id: String): Result<Unit>`.
  - Behavior updates: settings migration on startup/restore, auto-refresh re-evaluated after switch/activation/deactivation/delete-current with per-list timestamps, reminders built with `listId = currentListId`, EPG timestamp stored per `epgState.sourceId`, draft synced after any provider switch, delete cleans settings via `withoutProvider`, success toasts `"Nume actualizat"` / `"Listă actualizată"` (EN `"Name updated"` / `"Playlist updated"`), deactivate success `"Provider dezactivat"` (EN `"Provider deactivated"`).

- [ ] **Step 1: Write failing ViewModel tests** (update `JarvisViewModelTest.FakeStorage` already extended in Task 2; ensure it returns saved maps):
  - `startupMigratesLegacySettingsToCurrentProvider`: repo loaded with legacy source+channels+favorites + list; `InMemoryAppSettingsStore(AppSettings(liveGroup = "News", lastPlaylistRefreshAtMs = 111L, lastEpgRefreshAtMs = 222L, reminders = listOf(EpgReminder("ch1|5000", "ch1", "One", "Film", 5000L))))`; create VM with `settingsStore = store`; `advanceUntilIdle()`; assert store settings `groupSelections[currentId].live == "News"`, `lastPlaylistRefreshByList[currentId] == 111L`, `lastEpgRefreshBySource[sourceId] == 222L`, reminder has `listId == currentId` and new id; constructing a second VM on same store/repo does not duplicate reminder.
  - `selectProviderSwitchesDraftAndAutoRefreshesStaleProvider`: repo with two loaded providers A/B active current B, fake M3u content 2 channels; settingsStore autoRefreshHours = 12; VM init `advanceUntilIdle()` refreshes B once -> timestamp B > 0; set A stale/absent, call `vm.selectProvider(A.id)`, `advanceUntilIdle()` -> draft.listName == A.name, `ui.source.currentListId == A.id`, `lastPlaylistRefreshByList[A.id] > 0`, M3u fetch count increased for A; a second switch back to B with fresh B timestamp does not fetch B again.
  - `deactivateSwitchesOrShowsLastActiveError`: load A/B, current B; `vm.deactivateSavedList(B.id)` -> current A, draft listName A, toast `"Provider dezactivat"`; `vm.deactivateSavedList(A.id)` fails with toast `"Trebuie să rămână cel puțin un provider activ."`, current A.
  - `deleteSavedListCleansSettingsAndSwitchesDraft`: load A/B with current B; set settings containing reminders, groupSelections, lastPlaylistRefreshByList for A and B, lastEpgRefreshBySource for both sourceIds; record favorite/history under A and B; `vm.deleteSavedList(A.id)` -> A removed from both maps, reminders, timestamps; B entries remain; if A was current, draft syncs to B.
  - `toggleReminderUsesCurrentProviderId`: load A/B current B; `vm.toggleReminder(channel, futureProgram)` -> stored reminder `listId == B.id`, `id == EpgReminder.idFor(B.id, channel.id, startMs)`; toggle again removes it.
  - `renameAndRefreshSavedListUpdateDraftAndTimestamp` (suspend direct calls in `runTest` or launch): rename current list -> draft.listName updated, toast `"Nume actualizat"`, duplicate/invalid returns failure and leaves draft; refresh non/current succeeds -> `lastPlaylistRefreshByList[id] > 0`, toast `"Listă actualizată"`.
  - `restoreBackupMigratesLegacySettings`: use `BackupPayload(formatVersion = 1, source, channels, favorites, settings = AppSettings(liveGroup = "News", lastPlaylistRefreshAtMs = 111L, reminders = legacyReminder))` encoded via `BackupCodec`; `vm.restoreBackup(bytes, pass)` success -> settings migrated to restored current list id/source id (and no pre-restore timestamp override). Test can call `vm.createBackup`/`restoreBackup`; remember `backupBusy`.
- [ ] **Step 2: Implement ViewModel changes.**
  - Init order: after `repo.hydrate()` and `restoreDraft()` call `migrateSettingsForCurrentProvider()` then `maybeAutoRefresh()`. Helper reads `repo.state.value.currentListId` and `source?.sourceId`, calls `updateSettings { it.migrateForProvider(id, sourceId) }`.
  - EPG state collector: if `epgState.updatedAtMs > 0 && epgState.sourceId.isNotBlank()` and differs from `settings.lastEpgRefreshBySource[epgState.sourceId]`, `updateSettings { it.copy(lastEpgRefreshBySource = it.lastEpgRefreshBySource + (epgState.sourceId to epgState.updatedAtMs)) }`. `refreshEpg` stores `now` under current source id (fallback legacy field if none).
  - `maybeAutoRefresh`: use `hours > 0`, current source not `M3uFile`, `last = if (listId != null) settings.lastPlaylistRefreshByList[listId] ?: if (settings.lastPlaylistRefreshByList.isEmpty()) settings.lastPlaylistRefreshAtMs else 0L else settings.lastPlaylistRefreshAtMs`; refresh silently when `last <= 0 || now - last >= staleAfterMs` and not already refreshing.
  - `refreshPlaylist(silent)`: capture `listId = repo.state.value.currentListId` before launch; on success update `lastPlaylistRefreshByList + (listId to now)` when non-null, else old `lastPlaylistRefreshAtMs`.
  - `add syncDraftFromCurrent()` helper: take current list from `repo.state.value` (`currentListId` -> saved list, else source match), build `prefillFromSource(list.source).copy(listName = list.name, formReady = _ui.value.draft.formReady)`, `updateDraft { prefilled }`. Reuse in `activateSavedList` success, `selectProvider` success, `deactivateSavedList` success, delete-current success.
  - `selectProvider`: guard `if (_ui.value.source.loading) return`; launch `repo.selectProvider(id)`; onSuccess sync draft + `maybeAutoRefresh()`; onFailure `showToast(error.message ?: fallback)`.
  - `activateSavedList`: existing toast; call sync draft + `maybeAutoRefresh()`.
  - `deactivateSavedList`: launch repo; onSuccess sync draft + `maybeAutoRefresh()` + toast success; onFailure toast error message (skip default if null).
  - `deleteSavedList`: capture `list` and `wasCurrent = repo.state.value.currentListId == id`; onSuccess `updateSettings { it.withoutProvider(id, list?.source?.sourceId) }`; if wasCurrent sync draft; if current non-null maybeAutoRefresh; toast existing. Failure toast existing.
  - `saveCurrentList`: after repo success use `repo.state.value.currentListId` to find saved current list and set draft.listName to its name if different; toast unchanged.
  - `toggleReminder`: listId = repo.state.value.currentListId; construct `EpgReminder(id = EpgReminder.idFor(listId, channel.id, program.startMs), ..., listId = listId)`; hadReminder via `hasReminder(listId, channel.id, startMs)`.
  - `renameSavedList(id, newName)` (suspend): call `repo.renameSavedList`; onSuccess if `repo.state.value.currentListId == id` updateDraft `{ it.copy(listName = newName.trim()) }`; showToast success; return result; failure return result (dialog shows message).
  - `refreshSavedList(id)` (suspend): call `repo.refreshSavedList`; onSuccess `updateSettings { it.copy(lastPlaylistRefreshByList = it.lastPlaylistRefreshByList + (id to System.currentTimeMillis())) }`; showToast success; return result; failure return result.
  - `restoreBackup`: after repo success, if `payload.settings != null` call `updateSettings { payload.settings }` then `migrateSettingsForCurrentProvider()`, else just migrate; do not copy pre-restore timestamps over backup settings.
  - Settings/live screens: `ImSettingsPanes.kt` use `settings.remindersFor(ui.source.currentListId)`, `lastPlaylist = settings.lastPlaylistRefreshFor(ui.source.currentListId)`, `lastEpg = settings.lastEpgRefreshFor(ui.source.source?.sourceId)` for labels and diagnostics lines (keep `ImFormat.dateTime` only when `> 0`); diagnostics reminder count uses current reminders; `ImLiveTvScreen.kt` `hasReminder = ui.settings.hasReminder(ui.source.currentListId, channel.id, startMs)`.
  - `ImApp.kt`: derive `activeGroup` from `ui.settings.groupSelectionFor(ui.source.currentListId)` (live/movies/series fields) with blank -> `ChannelFilters.ALL`; `selectGroup` reads current selection and writes via `withGroupSelection(currentListId, updated.copy(...))`; playlistName fallback uses `savedLists.firstOrNull { it.id == ui.source.currentListId }?.name`.
- [ ] **Step 3: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImSettingsPanes.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImLiveTvScreen.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImApp.kt android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt
  git commit -m "feat(viewmodel): wire provider switching, settings migration and auto refresh"
  ```

---

### Task 8: Manager UI — Active Badges, Three-Button Rows, Modify Dialog

**Files:**
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImPlaylistsScreen.kt`
- Modify: `app/src/main/res/values/strings_im.xml`, `app/src/main/res/values-ro/strings_im.xml`
- Test: compile via CI + manual smoke (Task 10); no Compose UI test dependency exists.

**Interfaces:**
- Consumes: Task 7 VM methods `selectProvider` not here, `activateSavedList`, `deactivateSavedList`, `renameSavedList(id, newName): Result<Unit>`, `refreshSavedList(id): Result<Unit>`; `SourceState.activeListIds`, `currentListId`, `loading`.
- Produces: Expandable row actions + `ImModifyListDialog`.

- [ ] **Step 1: Add EN/RO strings.**
  - `values/strings_im.xml`: `im_deactivate` = `Deactivate`, `im_modify` = `Modify`, `im_modify_list_title` = `Modify list`, `im_provider_name_label` = `Provider name`, `im_save_name` = `Save name`, `im_refresh_list` = `Refresh list`.
  - `values-ro/strings_im.xml`: `im_deactivate` = `Dezactivează`, `im_modify` = `Modifică`, `im_modify_list_title` = `Modifică lista`, `im_provider_name_label` = `Nume provider`, `im_save_name` = `Salvează numele`, `im_refresh_list` = `Actualizează lista`.

- [ ] **Step 2: Update manager row/actions.**
  - `ImPlaylistsScreen` state `var modifyListId by rememberSaveable { mutableStateOf<String?>(null) }`; pass `onModify = { list -> modifyListId = list.id }` into `PlaylistManagerView`; `onDeactivate = viewModel::deactivateSavedList`.
  - Active badge condition = `list.id in source.activeListIds` (both normal rows and reorder rows); unsaved active row stays `active = true`. `activeInSaved = source.currentListId != null && saved.any { it.id == source.currentListId }`, `unsavedActive = activeSource != null && !activeInSaved`.
  - Change `PlaylistRow` params: `(name, subtitle, active, expanded, onClick, onToggleActive: (() -> Unit)?, onModify: (() -> Unit)?, onDelete: (() -> Unit)?, busy)`. When expanded and any action present (or specifically saved rows), render a single `Row` with three `PlaylistPillButton`s each `Modifier.weight(1f)`, `height = 40.dp`, `contentPadding = PaddingValues(horizontal = 4.dp)`: left label `if (active) stringResource(R.string.im_deactivate) else stringResource(R.string.im_activate)` calling `onToggleActive`; middle label `im_modify` calling `onModify`; right label `im_delete` calling `onDelete`. All `enabled = !busy`. Do not hide the left button for active lists anymore. Unsaved row has callbacks null (no action row).
  - `ManagerListPane` normal rows: `onToggleActive = if (list.id in source.activeListIds) ({ onDeactivate(list.id) }) else ({ onActivate(list.id) })`, `onModify = { onModify(list) }`, `onDelete = { onDelete(list.id) }`.

- [ ] **Step 3: Add `ImModifyListDialog`.**
  - Signature `@Composable private fun ImModifyListDialog(list: SavedList, busy: Boolean, onDismiss: () -> Unit, onSaveName: (String) -> Unit, onRefresh: () -> Unit)` or pass VM/callbacks; render `Dialog(onDismissRequest = { if (!busy) onDismiss() })` with `ImTheme` dark card; title `im_modify_list_title`; label `im_provider_name_label`; `OutlinedTextField`/playlist-style text field prefilled `list.name`, `onValueChange` clipping to 60 chars, singleLine; show `CircularProgressIndicator` while `busy`; inline error text if last action failed; buttons `Salvează numele` (calls `onSaveName(name.trim())`, disabled while busy or blank? allow blank to surface error or disable with `!busy && name.isNotBlank()`), `Actualizează lista` (calls `onRefresh`, disabled while busy; do not locally disable for `M3uFile`, repo returns existing message shown inline), and close/back action (text `im_back`) disabled while busy. Handle `Back` key via Dialog dismissRequest; focusable buttons for D-pad, initial focus on name field or first button; text field uses existing keyboard/ime conventions.
  - In `ImPlaylistsScreen`, resolve `val modifying = ui.source.savedLists.firstOrNull { it.id == modifyListId }`; if non-null show dialog with local `var submitting by remember(modifying.id) { mutableStateOf(false) }`, `var error by remember(modifying.id) { mutableStateOf<String?>(null) }`; on save/refresh launch `rememberCoroutineScope().launch { submitting = true; error = null; val result = if (save) viewModel.renameSavedList(id, name) else viewModel.refreshSavedList(id); submitting = false; if (result.isSuccess) modifyListId = null else error = result.exceptionOrNull()?.message }`; busy passed = `ui.source.loading || submitting || readingFile`; onOpen reset. If list vanishes while dialog open, don't render (and clear id in LaunchedEffect).

- [ ] **Step 4: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImPlaylistsScreen.kt android-native/app/src/main/res/values/strings_im.xml android-native/app/src/main/res/values-ro/strings_im.xml
  git commit -m "feat(ui): add active badges, deactivate/modify actions and modify-list dialog"
  ```

---

### Task 9: Provider Selector on Live, Movies, Series, and Favorites

**Files:**
- Create: `app/src/main/java/com/jarvis/iptv/ui/im/ImProviderSelector.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImLiveTvScreen.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImBrowseScreen.kt`
- Modify: `app/src/main/java/com/jarvis/iptv/ui/im/ImApp.kt`
- Test: compile via CI + manual smoke (Task 10).

**Interfaces:**
- Consumes: `SourceState.activeProviders`, `currentListId`, `loading`, `JarvisViewModel.selectProvider(id)`.
- Produces:
  - `@Composable internal fun ImProviderSelector(providers: List<SavedList>, selectedId: String?, focusedId: String?, loading: Boolean, onSelect: (String) -> Unit, modifier: Modifier = Modifier)` in new file.
  - `ImLiveTvScreen(..., onSelectProvider: (String) -> Unit, ...)` and `ImBrowseScreen(..., onSelectProvider: (String) -> Unit, ...)`; `ImApp` passes `viewModel::selectProvider` to Live + all three Browse routes (Movies, Series, Favorites).

- [ ] **Step 1: Create `ImProviderSelector`.**
  - Render nothing if `providers.size < 2` (screen also guards). `Row` with `Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())`, `horizontalArrangement = Arrangement.spacedBy(6.dp)`, vertical center, vertical padding 4dp/ horizontal 12-14dp as fits. Each provider: `ImPill(text = provider.name, selected = provider.id == selectedId, focused = provider.id == focusedId, onClick = { if (!loading && provider.id != selectedId) onSelect(provider.id) }, height = 32.dp, textSize = 11, modifier = Modifier.widthIn(max = 180.dp))`; `ImPill`'s Text already ellipsizes with bounded width. If `loading`, show `CircularProgressIndicator(color = ImColors.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp).align(Alignment.CenterVertically))` at end. Keep visuals consistent with `ImPill` (no new colors).

- [ ] **Step 2: Integrate Live TV screen (`ImLiveTvScreen.kt`).**
  - Add `onSelectProvider: (String) -> Unit` parameter after `onOpenRoute` (ImApp updated).
  - `val providers = ui.source.activeProviders; val showProviders = providers.size >= 2`; `var providerIndex by rememberSaveable { mutableIntStateOf(0) }`; LaunchedEffect on `providers.map { it.id }, ui.source.currentListId` when not focused or current changes clamp index to current provider's index (default 0).
  - Extend `GuideZone { TOP, PROVIDERS, ROWS }`. In `handleKey`:
    - center in `PROVIDERS`: if `action == ACTION_UP && repeatCount == 0 && !ui.source.loading` call `providers.getOrNull(providerIndex)?.let { if (it.id != ui.source.currentListId) onSelectProvider(it.id) }`.
    - left/right in `PROVIDERS`: `providerIndex = (providerIndex ± 1).coerceIn(0, providers.lastIndex)`; up -> `focusZone = TOP`; down -> `focusZone = ROWS` (ensure `focusedIndex` valid).
    - from `TOP` down: if `showProviders` set `focusZone = PROVIDERS`, `providerIndex = providers.indexOfFirst { it.id == ui.source.currentListId }.coerceAtLeast(0)` else ROWS.
    - from `ROWS` up when `focusedIndex == 0`: if `showProviders` -> PROVIDERS else TOP/group as now.
    - Guard existing branches when `showProviders` false.
  - Render: in TV Column after `GuideInfoPane(...)` (before `GuideTimelineHeader`) and in phone Column after the tabs Row (after the second row; add before list/status content) insert `if (showProviders) ImProviderSelector(providers, ui.source.currentListId, focusedId = providers.getOrNull(providerIndex)?.id.takeIf { focusZone == GuideZone.PROVIDERS }, loading = ui.source.loading, onSelect = onSelectProvider, modifier = Modifier.fillMaxWidth())`. Ensure empty-channels state still shows selector? If providers>=2 but current loading failed? `liveChannels.isEmpty()` branch currently replaces whole tree; on switch failure previous provider remains with channels, so selector stays in normal layout; if no channels and providers>=2 maybe show selector above status is optional; keep only in normal layout to minimize risk, but user can use menu manager.

- [ ] **Step 3: Integrate Browse screen (`ImBrowseScreen.kt`).**
  - Add `onSelectProvider: (String) -> Unit` param; same `providers/showProviders/providerIndex` logic and `BrowseZone.PROVIDERS` between TOP and GRID.
  - Key handling:
    - center in PROVIDERS calls `onSelectProvider` on ACTION_UP/repeat 0 if not loading and id != current.
    - left/right step providerIndex; up -> TOP; down -> GRID (reset gridIndex? keep).
    - TOP down: if showProviders -> PROVIDERS with current index else GRID.
    - GRID up when `gridIndex < columns`: if showProviders -> PROVIDERS else TOP + existing topIndex choice.
    - PANE zones unchanged.
  - Render `if (showProviders) ImProviderSelector(...)` in Column after the header Row (and after phone tabs row if !isTv; simplest: right after header Row for both TV/phone, before tabs row? Design says main menu row; place after header Row and before phone tabs for TV, and after phone tabs for phone by inserting two conditional places or one after tabs for both; choose after the existing `if (!isTv) { tabs Row }` block, so TV gets row below header, phone below tabs). Pass focusedId when `focusZone == BrowseZone.PROVIDERS`.
  - `LaunchedEffect` when provider changes: existing `LaunchedEffect(filtered.size, selectedGroup, kind)` resets grid; also add `ui.source.currentListId` reset effect `gridIndex = 0` to avoid stale grid position on provider switch; do not steal focus from selector.

- [ ] **Step 4: Wire in `ImApp.kt`** pass `onSelectProvider = viewModel::selectProvider` to `ImLiveTvScreen` and each `ImBrowseScreen` (Movies, Series, Favorites). `ImGuideScreen`/others stay current-provider only.

- [ ] **Step 5: Commit.**
  ```bash
  git add android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImProviderSelector.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImLiveTvScreen.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImBrowseScreen.kt android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImApp.kt
  git commit -m "feat(ui): add provider selector with D-pad focus to main screens"
  ```

---

### Task 10: CI Verification, Suricode Gate, PR, and Smoke

**Files:**
- No source files; only fixes CI/Sunicode/manual issues may require.

- [ ] **Step 1: Local static checks (no Gradle/kotlinc).**
  - `git status --short` confirms only plan/source/test/string files changed and `subagent-scan-2026-12-20.md` untouched/untracked.
  - `git diff --check` clean; verify the diff adds no banned reference-player name (check case-insensitive against the forbidden string from local context without writing it into tracked files).
  - Review expected interface names/signatures across tasks: `SourceState.activeListIds/currentListId/hiddenChannelIds/activeProviders`, `SourceStorage` new methods, `AppSettings` helper names, `SourceRepository` new methods, `JarvisViewModel` new methods; all call sites compile-consistent.

- [ ] **Step 2: Push branch and wait for GitHub CI (only validation allowed).**
  - `git push -u origin feat/multiprovider-grupuri-subtitrari-dolby`
  - Watch workflow `android-native.yml` (`Kotlin tests + APK` / `./gradlew testDebugUnitTest assembleRelease --no-daemon`) to completion; do not modify workflow files. Fix any compile/test failures with new commits using edit/write, push, re-watch until green. Record exact test/build evidence.

- [ ] **Step 3: Suricode routine after every push.**
  - Call `start_scan` with repo id `3a9ee681-2f78-41b1-b34b-7e636e47326f`; read `expectedFinishAt`, wait (no tight polling), call `get_scan_status`; when succeeded call `get_scan_fixes` (wait a minute if triage not finished). Record every finding; fix all `fix`/`rotate` findings (credentials first), push fixes, start next scan, repeat until a later scan stops reporting fixed findings. Do not self-dismiss findings.

- [ ] **Step 4: PR and merge gate.**
  - Open PR from `feat/multiprovider-grupuri-subtitrari-dolby` to `main` with summary/CI evidence. Wait for PR checks green (and required scans clean). Merge using existing repo convention only after green; never push `main` directly. After merge, delete branch only if workflow/repo convention does it.

- [ ] **Step 5: Manual smoke (no injected TV input).**
  - Download CI release APK; install on phone normally. On TV box, only when not playing anything: install via adb, launch with `am start -n com.jarvis.iptv/.MainActivity`; never inject taps/keyevents/reboot; no watcher/forward left behind.
  - Ask user to verify on TV with remote + phone touch: two active providers visible in manager with `Activ` badge and left button `Dezactivează`; provider selector appears only with ≥2 active and D-pad left/right/center switches lists, D-pad up/down exits row, loading indicator shows; switch preserves separate favorites/groups/history/positions; `Modifică` saves a unique name and refreshes a list (local-file shows refusal; network failure keeps old data); `Șterge` last/current handles switch or empty state; `Dezactivează` last active shows refusal message; legacy data/backup v1 restores. Clean up any adb forward/watcher/files used.
