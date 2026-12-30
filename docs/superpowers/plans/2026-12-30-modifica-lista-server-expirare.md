# Modifică listă: server editabil, expirare automată și MAC pe telefon — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Allow editing all playlist server/config fields from „Modifică lista", store and display automatic Stalker expiry from the portal profile, and accept an optional MAC on the phone list-send page.

**Architecture:** `StalkerLoadResult.expiresAt` carries the portal `expire` timestamp into `SavedList.expiresAt`; `SavedListEdit` carries per-type editable source fields into `SourceRepository.updateSavedList`; the phone server adds `mac` to `PhoneListPayload` and the VM passes it to `loadM3uUrl`.

**Tech Stack:** Kotlin, Jetpack Compose, kotlinx.serialization, JUnit4, coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-30-modifica-lista-server-expirare-design.md`

## Global Constraints

- Keep MAC/portal/credentials out of logs in clear text; reuse existing masking.
- `SavedList.expiresAt` must be optional with default `null` so older encrypted JSON loads unchanged.
- Keep existing `updateSavedList(id, newName, newMac)` call compatibility for `renameSavedList` and existing tests.
- All user-visible strings must exist in both `values/strings_im.xml` and `values-ro/strings_im.xml`.
- Do not change phone remote token/security behavior.

## Review Focus

- Stalker `expire` values as numeric strings, epoch seconds, epoch milliseconds, `"0"`, blank, and missing keys.
- Changing portal/MAC must clear stale expiry and must not clear expiry on unrelated rename.
- Invalid URLs/MACs/empty credentials must fail without mutating saved state or current source.
- Phone MAC validation: blank MAC still valid for plain M3U/portal links; malformed non-blank MAC rejected with 400 and value preserved in re-rendered form.
- Expiry display around exact expiry instant and distant future/past dates.

---

### Task 1: Stalker expiry parsing and model field

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/StalkerClient.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/StalkerClientTest.kt`
- Maybe test: `android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Produces: `SavedList.expiresAt: Long? = null`
- Produces: `StalkerLoadResult.expiresAt: Long? = null`
- Produces: `internal fun parseStalkerExpireMs(raw: String?): Long?` in `StalkerClient.kt`
- Produces: `StalkerClient.load`/`loadLive` return `expiresAt` parsed from `profile["expire"].text()`

- [ ] **Step 1:** Add failing tests:
```kotlin
@Test fun parseStalkerExpireHandlesSecondsMillisZeroAndBlank() {
    assertEquals(1_767_225_600_000L, parseStalkerExpireMs("1767225600"))
    assertEquals(1_767_225_600_000L, parseStalkerExpireMs("1767225600000"))
    assertNull(parseStalkerExpireMs("0"))
    assertNull(parseStalkerExpireMs(""))
    assertNull(parseStalkerExpireMs(null))
}
```
and a `StalkerClientTest` load test with profile JSON `"expire":"1767225600"` asserting `result.expiresAt == 1_767_225_600_000L` (extend an existing load fixture rather than building a new HTTP harness).
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests 'com.jarvis.iptv.data.remote.StalkerClientTest'` and verify failure.
- [ ] **Step 3:** Add `expiresAt` to `SavedList`/`StalkerLoadResult` with default `null`; implement `parseStalkerExpireMs`: blank/`0`/non-positive -> `null`; values `< 10_000_000_000L` are seconds `* 1000L`, larger values are already milliseconds. Capture the profile in `load()` and `loadLive()`: `val profile = getProfile(...)` then set `expiresAt = parseStalkerExpireMs(profile["expire"].text())` on the returned `StalkerLoadResult`. Update all constructor call sites and fakes if needed (default keeps them compiling).
- [ ] **Step 4:** Re-run targeted tests; expect PASS.
- [ ] **Step 5:** Commit with message `feat(v73): parse Stalker expiry from portal profile`.

### Task 2: Repository persists expiry and accepts full SavedListEdit

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/model/Models.kt` (`SavedListEdit`)
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/repository/SourceRepository.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/repository/SourceRepositoryTest.kt`

**Interfaces:**
- Produces:
```kotlin
data class SavedListEdit(
    val name: String,
    val portal: String? = null,
    val mac: String? = null,
    val url: String? = null,
    val epgUrl: String? = null,
    val host: String? = null,
    val username: String? = null,
    val password: String? = null,
)
```
- Produces:
```kotlin
suspend fun updateSavedList(id: String, edit: SavedListEdit): Result<Unit>
suspend fun updateSavedList(id: String, newName: String, newMac: String? = null): Result<Unit> =
    updateSavedList(id, SavedListEdit(name = newName, mac = newMac))
```
- `renameSavedList(id, newName)` delegates to `updateSavedList(id, SavedListEdit(name = newName))`.
- `LoadedSource.expiresAt: Long? = null`; Stalker load/refresh paths propagate it.

- [ ] **Step 1:** Add failing repository tests:
  - `stalkerLoadStoresExpiryAndRefreshUpdatesIt`: FakeStalker returns `expiresAt = 1_767_225_600_000L`; after `loadStalker`, saved list has that value. Change fake result to `1_800_000_000_000L`, call `refreshSavedList(id)`, assert list and current state updated.
  - `updateSavedListEditsStalkerPortalMacAndClearsExpiry`: edit `SavedListEdit(name="B", portal="http://new.example/c/", mac="11-22-33-44-55-66")`; assert source portal/mac normalized, `expiresAt == null`, current source updated.
  - `updateSavedListEditsM3uAndXtreamFields`: M3U URL/mac/epg edit succeeds and normalizes; Xtream host/user/pass edit succeeds; invalid URL/MAC/blank credentials fail and leave state unchanged.
  - `renameSavedListKeepsExpiry`: renaming a Stalker list does not clear `expiresAt`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests 'com.jarvis.iptv.data.repository.SourceRepositoryTest'` and verify the new tests fail.
- [ ] **Step 3:** Implement:
  - `LoadedSource(..., expiresAt = null)`, pass `expiresAt = loaded.expiresAt` from `loadStalkerSource` and `loadSource` Stalker branch.
  - `saveListEntry(..., expiresAt: Long? = null)`: new list uses it; matched list uses `expiresAt ?: match.expiresAt`.
  - `refreshSavedList`: `expiresAt = loaded.expiresAt ?: existing.expiresAt`.
  - Rewrite `updateSavedList` to validate per source type using existing helpers: Stalker `StalkerUtils.normalizePortal`/`normalizeMac`; M3U `UrlSafety.isHttpUrl`, optional `MacUtils.normalize`, optional EPG via `normalizeManualEpgUrl` (empty clears); Xtream nonblank host valid HTTP URL + nonblank user/pass; M3uFile leaves source unchanged. Null edit fields mean unchanged. If source changed, Stalker `expiresAt = null`; update current source/storage as existing code does.
- [ ] **Step 4:** Re-run repository tests; expect PASS.
- [ ] **Step 5:** Commit with message `feat(v73): persist expiry and edit all playlist source fields`.

### Task 3: ViewModel wraps SavedListEdit and syncs all draft fields

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- Consumes `SavedListEdit`, `SourceRepository.updateSavedList(id, edit)`.
- Produces `JarvisViewModel.updateSavedList(id: String, edit: SavedListEdit): Result<Unit>` plus existing 3-arg overload.
- `applySavedListUpdate` updates draft listName + portal/mac (Stalker), m3uUrl/m3uMac/epgUrl (M3U URL), host/username/password (Xtream).

- [ ] **Step 1:** Add failing VM test(s): after creating active Stalker list, call `vm.updateSavedList(id, SavedListEdit(name = "Renamed", portal = "http://new.example/c/", mac = "11-22-33-44-55-66"))`; assert repo source and `ui.draft` portal/mac/listName updated. Add analogous M3U/Xtream draft assertions.
- [ ] **Step 2:** Run targeted `JarvisViewModelTest` and verify failure.
- [ ] **Step 3:** Implement overloads and draft sync; keep existing 3-arg tests passing.
- [ ] **Step 4:** Re-run VM tests; expect PASS.
- [ ] **Step 5:** Commit with message `feat(v73): sync edited playlist fields to view model draft`.

### Task 4: Phone MAC field end-to-end

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneListServer.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneListServerTest.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/JarvisViewModelTest.kt`

**Interfaces:**
- `PhoneListPayload.mac: String = ""`; `val validMac: Boolean` (blank or `AA:BB:CC:DD:EE:FF` with `:-`); `isValid` requires valid link/Xtream AND validMac; `normalized()` trims and uppercases MAC.
- HTML form adds `<input name="mac" maxlength="17" placeholder="00:1A:79:12:34:56" ...>` with label `"Adresă MAC (opțional)"` / `"MAC address (optional)"`; error re-render preserves value.
- POST parses `fields["mac"]`; malformed non-blank MAC returns 400 with message `"Adresa MAC nu este validă (AA:BB:CC:DD:EE:FF)."` / English equivalent.
- VM `receiveListFromPhone`: for links sets `draft.m3uMac = normalized.mac` and calls `repo.loadM3uUrl(normalized.link, normalized.mac.ifEmpty { null }, listName.ifEmpty { null })`.

- [ ] **Step 1:** Add failing tests:
  - `PhoneListServerTest`: submit `link=http://example.com/list.m3u` + `mac=00:1a:79:aa:bb:cc` returns 200, payload `mac == "00:1A:79:AA:BB:CC"`; malformed `mac=bad` returns 400, `error` present, page contains preserved value/field; blank MAC with valid M3U link still 200.
  - `JarvisViewModelTest.receiveListFromPhonePassesMacToStalkerPortal`: payload `link="http://portal.example/c/"`, `mac="00:1a:79:aa:bb:cc"`, `name="Portal";` FakeStalker records call and saved source is Stalker with normalized MAC. Also test plain M3U MAC forwarded to FakeM3u fetch.
- [ ] **Step 2:** Run `PhoneListServerTest` + `JarvisViewModelTest`; verify failure.
- [ ] **Step 3:** Implement payload/form/validation/VM wiring; add strings inline using `AppMessages.t` like existing server page.
- [ ] **Step 4:** Re-run tests; expect PASS.
- [ ] **Step 5:** Commit with message `feat(v73): allow sending MAC with phone playlist`.

### Task 5: Modify-list dialog fields, expiry display and strings

**Files:**
- Create: `android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImPlaylistExpiry.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/im/ImPlaylistsScreen.kt`
- Modify: `android-native/app/src/main/res/values/strings_im.xml`
- Modify: `android-native/app/src/main/res/values-ro/strings_im.xml`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/ui/im/ImPlaylistExpiryTest.kt`

**Interfaces:**
- `internal data class PlaylistExpiryState(val expired: Boolean, val daysLeft: Int)`
- `internal fun playlistExpiryState(expiresAtMs: Long, nowMs: Long): PlaylistExpiryState` — expired when `expiresAtMs <= nowMs`; daysLeft = ceil((expiresAtMs - nowMs)/86_400_000).
- `ImModifyListDialog(..., onSave: (SavedListEdit) -> Unit, ...)` displays per source: Stalker name+server+MAC+expiry read-only; M3U URL name+URL+optional MAC+optional EPG; Xtream name+host+user+pass; M3uFile name only. Validation mirrors add form; Save disabled for local invalid fields; errors shown from VM result.
- `savedSubtitle(list)` appends expiry (`Expiră d MMM yyyy`, `Expirată`, or nothing if unknown) for Stalker rows with `expiresAt != null`.
- New EN/RO strings: `im_modify_field_server` ("Server"/"Server"), `im_expiry_label` ("Expiry"/"Expirare"), `im_expiry_unknown` ("Not available"/"Nedisponibilă"), `im_expiry_expired` ("Expired on %1$s"/"Expirată la %1$s"), `im_expiry_date` ("Expires: %1$s (in %2$d days)"/"Expiră: %1$s (în %2$d zile)"), `im_playlist_expires_short` ("Expires %1$s"/"Expiră %1$s"), `im_playlist_expired_short` ("Expired"/"Expirată"), `im_playlist_field_mac_optional`.

- [ ] **Step 1:** Add `ImPlaylistExpiryTest`: exact expiry instant -> expired; 1 ms before -> not expired, daysLeft=1; 2 days + 1 hour -> daysLeft=3; past -> expired; far future -> computed days.
- [ ] **Step 2:** Run test and verify missing helper fails.
- [ ] **Step 3:** Implement helper, dialog fields/validation/expiry display, list subtitle expiry, caller `onSave = { edit -> viewModel.updateSavedList(modifying.id, edit) }`, strings EN/RO.
- [ ] **Step 4:** Run `ImPlaylistExpiryTest` + targeted `JarvisViewModelTest`/`SourceRepositoryTest`/`PhoneListServerTest`/`StalkerClientTest`; run `./gradlew :app:compileDebugKotlin` to validate Compose/resources.
- [ ] **Step 5:** Commit with message `feat(v73): edit servers and show automatic expiry in playlist dialog`.

### Task 6: Final verification and delivery

- [ ] Run full `:app:testDebugUnitTest` and `git diff --check`.
- [ ] Push branch, open PR, wait CI green; fix any failures.
- [ ] After user verifies TV/phone, merge; run Suricode scan per repo routine.
