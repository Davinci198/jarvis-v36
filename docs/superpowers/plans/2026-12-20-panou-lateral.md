# Panou lateral categorii Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a left navigation panel with fixed LIVE / VOD / SERIES / FAVS / SRC tabs, provider-ordered groups, swipe + D-pad remote control, replacing the bottom tab bar.

**Architecture:** `ModalNavigationDrawer` owns swipe/scrim; a root `onPreviewKeyEvent` handler drives remote navigation deterministically while the panel is open. Provider group order is persisted in `ProviderGroups` alongside the encrypted channels envelope; `ChannelFilters` preserves that order and fixes group normalization.

**Tech Stack:** Kotlin, Jetpack Compose Material3, Media3 (untouched), kotlinx.serialization, JUnit4.

**Spec:** `docs/superpowers/specs/2026-12-20-panou-lateral-design.md`

## Global Constraints

- Android-only Kotlin/Compose; package `com.jarvis.iptv`; no iOS/web/backend.
- **Never run local Gradle builds/tests** (user rule: phone burns); verify only through GitHub Actions CI (`gh run watch`) and `adb install`/`adb logcat -s JARVIS`.
- Logs via `JarvisLog` tag `JARVIS`; sanitized (no passwords, full MAC, tokens, credentialed URLs).
- Never merge to `main` without explicit user confirmation.
- Preserve existing playback (OkHttp media data source), favorites, Stalker/Xtream/M3U loading, SRC screen, player.
- Romanian UI copy; keep existing JARVIS HUD theme (`JarvisColors`, `JarvisFontFamily`).

## Review Focus

- Group with trailing/leading spaces (e.g. `Romania `) must display trimmed and filter correctly.
- Provider order must not be alphabetically sorted; M3U first-appearance order, Xtream/Stalker category order.
- `Serialul Pro` and episode names (`S01 E01`) must classify as SERIES; `Filme ...` as VOD.
- Remote D-pad ← must open the panel from the list without changing focus/search text; Back must close the panel.
- Empty/uncategorized channels and switching to a list without the previously selected group must fall back to `ALL` without crashing.

---

### Task 1: Provider groups, M3U classification, ChannelFilters ordering

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/data/model/ProviderGroups.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/M3uParser.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/channels/ChannelFilters.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/M3uParserTest.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/channels/ChannelFiltersTest.kt`

**Interfaces:**
- Produces:
  - `@Serializable data class ProviderGroups(val live: List<String> = emptyList(), val vod: List<String> = emptyList(), val series: List<String> = emptyList())` with `fun forKind(kind: ChannelKind): List<String>` and `fun isEmpty(): Boolean`.
  - `fun deriveProviderGroups(channels: List<Channel>): ProviderGroups`
  - `fun orderedGroupNames(channels: List<Channel>, providerOrder: List<String>): List<String>`
  - `ChannelFilters.ALL = "ALL"`, `ChannelFilters.UNCATEGORIZED = "UNCATEGORIZED"`, `fun groupNames(channels, providerOrder = emptyList()): List<String>`, `fun groups(channels, providerOrder = emptyList()): List<String>`, `fun groupCounts(channels): Map<String, Int>`, `fun matchesGroup(channel, group): Boolean`.
  - `M3uParser.detectKind(group: String, url: String, name: String = ""): ChannelKind`.

- [ ] **Step 1: Write failing tests** in `M3uParserTest.kt`: `Filme 4K` + `.mp4` → VOD, `Serialul Pro` + `.mp4` → SERIES, `Black Doves` with name `Black Doves S01 E01` → SERIES, trailing-space group trimmed; in `ChannelFiltersTest.kt`: provider order preserved (`listOf("ALL", "Romania", "GERMANIA", "Filme 4K")`), trailing-space group matches, `UNCATEGORIZED` at end, `groupCounts`.
- [ ] **Step 2: Implement** `ProviderGroups.kt`, trim groups in `M3uParser.parse`, extend regexes (`SERIES_RE` includes `serial(?:ul|e)?`, `EPISODE_RE = \bS\d{1,2}\s*E\d{1,3}\b`, `VOD_RE` includes `filme?|desene|adult|xxx`), update `ChannelFilters` to use `orderedGroupNames` + normalized group matching (no `.sorted()`).
- [ ] **Step 3: Commit** `feat(kotlin): preserve provider group order and fix M3U kinds`.

### Task 2: Persist provider groups through clients, storage and repository

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/SourceStorage.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/storage/EncryptedSourceStorage.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/XtreamClient.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/StalkerClient.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/storage/EncryptedSourceStorageTest.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- `PersistedData(..., providerGroups: ProviderGroups = ProviderGroups())`
- `SourceStorage.saveChannels(source, channels, groups: ProviderGroups = ProviderGroups())`
- `XtreamLoadResult(channels, warnings, groups: ProviderGroups = ProviderGroups())`
- `StalkerLoadResult(portal, mac, channels, warnings, groups: ProviderGroups = ProviderGroups())`
- `SourceState(..., providerGroups: ProviderGroups = ProviderGroups())`
- `ChannelsEnvelope` gains `val groups: ProviderGroups = ProviderGroups()`; legacy envelopes/plain lists derive groups from channels.

- [ ] **Step 1: Tests** for envelope roundtrip of `ProviderGroups`, legacy fallback, Xtream/Stalker category order, repository state groups.
- [ ] **Step 2: Implement** envelope `groups`, fallback `deriveProviderGroups`, Xtream ordered categories (`liveCats`/`vodCats`/`seriesCats` order), Stalker `genres.values` order, repository `LoadedSource(source, channels, groups)` and `state.providerGroups`.
- [ ] **Step 3: Commit** `feat(kotlin): persist provider group order`.

### Task 3: Drawer panel UI + remote/touch navigation + list integration

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/CategoryPanel.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisApp.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/channels/ChannelListScreen.kt`

**Interfaces:**
- `ChannelListScreen(kind, title, channels, favorites, providerGroups, activeGroup, onGroupChange, onOpenMenu, onSearchFocusChanged, source, loading, error, onToggleFavorite, onPlay, modifier)`.
- `CategoryPanel(channels, favorites, providerGroups, panelTabIndex, panelLevel, panelIndex, activeTab, activeGroup, panelGroups, onSelectTab, onSelectGroup, onClose)`.
- `JarvisApp`: `ModalNavigationDrawer` + `rememberDrawerState(DrawerValue.Closed)`, root `onPreviewKeyEvent`, `BackHandler(drawerState.isOpen)`, logs `UI panel open/close/kind/group`.

- [ ] **Step 1: Implement `CategoryPanel.kt`** with fixed 5-tab row (`LIVE | VOD | SERIES | FAVS | SRC`), `LazyColumn` of `TOATE` + groups with counts, remote highlight states, auto-scroll to `panelIndex`.
- [ ] **Step 2: Rework `JarvisApp.kt`**: remove bottom bar, add drawer + key handler:
  - open: swipe, `☰`, D-pad ← on channel screens when `!searchFocused`, `KEYCODE_MENU`;
  - panel open: ←/→ cycles tabs (kind tabs apply immediately and reset group to ALL), ↓ enters groups, ↑ back to tabs / previous group, OK selects tab/group and closes, Back closes; consume all panel keys;
  - group selection sets `selectedTabName` + `activeGroup`; switching list resets group to ALL.
- [ ] **Step 3: Update `ChannelListScreen.kt`**: remove group chips row, use provider-ordered groups from `providerGroups.forKind(kind)`, add `☰` button + active group subtitle, report search focus.
- [ ] **Step 4: Commit** `feat(kotlin): add swipeable remote-friendly category panel`.

### Task 4: CI build + device verification

- [ ] **Step 1:** Push branch `feat/panou-lateral`; wait for GitHub Actions run success (unit tests + APK).
- [ ] **Step 2:** Download artifact, `adb -s emulator-5554 install -r`, launch app, check `adb logcat -d -s JARVIS` for hydrate + no crash.
- [ ] **Step 3:** Verify with user/remote: D-pad ← opens panel, ←/→ switches LIVE/VOD/SERIES, ↓ enters groups, OK selects group, Back closes; swipe works on phone; groups in provider order (Romania, ⭐⭐⭐GERMANIA⭐⭐⭐, ..., Filme 4K, ..., Serialul Pro).
- [ ] **Step 4:** Commit any fixes; re-run CI.
