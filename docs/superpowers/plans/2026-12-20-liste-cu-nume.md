# Liste salvate cu nume Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Allow multiple named saved playlists (M3U URL/file, Xtream, Stalker) with encrypted per-list channels, activation, deletion and a name field in SRC.

**Architecture:** Encrypted index `List<SavedList>` in prefs (`jarvis.lists.v1`) + one encrypted `ChannelsEnvelope` per list in `filesDir/lists/<id>.enc`. `SourceRepository` upserts by trimmed case-insensitive name on successful load or via `saveCurrentList`, and activates/deletes lists while keeping the existing active-source persistence.

**Tech Stack:** Kotlin, kotlinx.serialization, existing `Crypto`/`KeyValueStore`, Compose Material3, JUnit4.

**Spec:** `docs/superpowers/specs/2026-12-20-liste-cu-nume-design.md`

## Global Constraints

- Android-only Kotlin/Compose; no local Gradle builds/tests (verify in GitHub Actions only).
- Logs `JARVIS` sanitized; never log passwords, full MAC, tokens, credentialed URLs.
- Never merge to `main` without explicit user confirmation.
- Backward compatible with existing encrypted `channels.enc` and prefs; same package/version style.

## Review Focus

- Blank name auto-generates unique `Listă 1`, `Listă 2` without colliding with existing names.
- Same name (case-insensitive, trimmed) updates existing list, keeping id/createdAt and replacing source/channels.
- Deleting the active list clears active source/channels but leaves other saved lists intact.
- Per-list file id is validated (`[A-Za-z0-9_-]{1,80}`) so malformed index cannot traverse paths.
- Old unnamed active source is shown as `Listă activă` and can be saved via `SALVEAZĂ CURENTA` without re-downloading.

---

### Task 1: Models + encrypted storage for saved lists

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/SourceStorage.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/EncryptedSourceStorage.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt`

**Interfaces:**
- `@Serializable data class SavedList(val id: String, val name: String, val source: SourceConfig, val channelCount: Int = 0, val createdAt: Long = 0L, val updatedAt: Long = 0L)`
- `FormDraft` gains `val listName: String = ""`.
- `data class StoredChannels(val channels: List<Channel>, val groups: ProviderGroups)`
- `PersistedData` gains `val savedLists: List<SavedList> = emptyList()`.
- `SourceStorage` gains:
  - `suspend fun saveSavedLists(lists: List<SavedList>)`
  - `suspend fun saveListChannels(list: SavedList, channels: List<Channel>, groups: ProviderGroups)`
  - `suspend fun loadListChannels(list: SavedList): StoredChannels?`
  - `suspend fun deleteListChannels(listId: String)`

- [ ] **Step 1: Failing storage tests**: roundtrip 2 saved lists + channels isolated per list; delete list file; invalid id returns null; legacy channels.enc without groups derives provider groups; no plaintext credentials in prefs/files.
- [ ] **Step 2: Implement** `SavedList`, `FormDraft.listName`, encrypted index key `jarvis.lists.v1`, per-list files `lists/<id>.enc` atomic tmp+rename, `StoredChannels`, redaction/restore via `XtreamUrls`, group derivation fallback.
- [ ] **Step 3: Commit** `feat(kotlin): persist named saved lists encrypted`.

### Task 2: Repository saved-list lifecycle

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- `SourceState` gains `val savedLists: List<SavedList> = emptyList()`.
- `loadM3uUrl(url, mac, listName: String? = null)`, `loadM3uRaw(content, listName: String? = null)`, `loadXtream(host, username, password, listName: String? = null)`, `loadStalker(portal, mac, listName: String? = null)` — all return `Result<Unit>` and auto-save list (name or auto `Listă N`).
- `suspend fun saveCurrentList(name: String?): Result<Unit>`
- `suspend fun activateSavedList(id: String): Result<Unit>`
- `suspend fun deleteSavedList(id: String): Result<Unit>`

- [ ] **Step 1: Failing repo tests**: load with name creates saved list with channels file; blank name creates `Listă 1` then `Listă 2`; same name updates existing id; `saveCurrentList` saves active without network; activate restores source/channels/providerGroups and persists active; delete active clears source/channels; hydrate loads savedLists.
- [ ] **Step 2: Implement** upsert by trimmed name ignoreCase, auto-name, list channel save before index, activate/delete state transitions, sanitized logs.
- [ ] **Step 3: Commit** `feat(kotlin): add saved list activate, delete and save-current`.

### Task 3: ViewModel + SRC UI (name field, saved list cards)

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisUiState.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/sources/SourcesScreen.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- `DraftState.listName: String = ""`; `DraftField.LIST_NAME`; `fun onListNameChange(v: String)`.
- `submit()` passes `listName.trim().ifEmpty { null }`; `loadM3uFile` passes listName.
- `fun saveCurrentList()`, `fun activateSavedList(id: String)`, `fun deleteSavedList(id: String)` with toasts and logs.
- SRC: `ListNameField` above mode selector; `SavedListsPanel` after form: active unsaved card `Listă activă`, saved list cards with name, type + masked target, channel count, `ACTIVĂ` badge, `ACTIVEAZĂ` / `ȘTERGE`, plus `SALVEAZĂ CURENTA`.

- [ ] **Step 1: Failing ViewModel tests** for listName draft persistence/merge and save/activate/delete delegation + toasts.
- [ ] **Step 2: Implement** draft field, actions, SRC UI with masked target helper (`UrlSafety.maskUrl`/`maskMac`), focusable buttons for TV.
- [ ] **Step 3: Commit** `feat(kotlin): add list name field and saved lists panel in SRC`.

### Task 4: CI + device verification

- [ ] **Step 1:** Push branch; wait for GitHub Actions success.
- [ ] **Step 2:** Download APK, `adb install -r`, load a list with a name, check `JARVIS` logs and SRC saved cards; activate another list, delete a list; restart app and confirm active list restored.
- [ ] **Step 3:** Fix any issues, re-run CI.
