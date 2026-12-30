# Phone Remote Improvements Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Bring the phone remote page to parity with Settings → Remote keys and add phone-to-TV text entry for search, provider forms and other focused fields.

**Architecture:** Extend the existing token-protected `PhoneRemoteServer` with missing key actions and a `POST /r/<token>/text` endpoint; dispatch new keys and injected text through `MainActivity` on the UI thread. Rebuild the inline HTML/CSS/JS in `PhoneRemoteServer` around compact control groups, a keyboard panel and a collapsed LAN settings card.

**Tech Stack:** Kotlin, Android `KeyEvent`/`InputConnection`/`KeyCharacterMap`, existing JDK `ServerSocket` HTTP server, inline HTML/CSS/JS, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-29-telecomanda-telefon-imbunatatiri-design.md`

## Global Constraints

- No new Gradle dependencies.
- Phone page text stays bilingual via `AppMessages.t("English", "Română")`; Android UI strings remain EN/RO XML pairs.
- No text body in logs (provider URLs may contain credentials).
- Keep token guard, 60-minute session TTL and existing CSP/security headers.
- No Python file editing; edit files with surgical edit/write tools.
- Build/test only through GitHub CI (`./gradlew testDebugUnitTest assembleRelease --no-daemon`); no local Gradle.
- No direct pushes to `main`; work on `feat/v72-phone-remote`, PR only.

## Review Focus

- Diacritics and URL characters in phone text must arrive byte-for-byte at the TV text callback; test with `"Căutare: http://x/y?a=1&b=2"`.
- Empty or oversized text must be rejected without invoking `onText`; test both 400 paths.
- `/text` with wrong method or wrong token must not inject text; test 405 and wrong-token 404.
- All missing `RemoteKey` buttons plus keyboard/backspace must be present in served HTML; test `data-action` and input attributes.
- LAN settings must stay collapsed by default and file upload controls must remain reachable; test `<details>` and upload/export controls in HTML.

---

### Task 1: Missing remote keys and text action model

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt`

**Interfaces:**
- Consumes: existing `PhoneRemoteAction.fromWire(value: String): PhoneRemoteAction?`
- Produces: `PhoneRemoteAction` entries `GUIDE("guide")`, `PREVIOUS("previous")`, `NEXT("next")`, `RED("red")`, `GREEN("green")`, `YELLOW("yellow")`, `BLUE("blue")`, `BOOKMARK("bookmark")`, `BACKSPACE("backspace")`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test
fun parsesKnownWireActionsOnly() {
    assertEquals(PhoneRemoteAction.CHANNEL_UP, PhoneRemoteAction.fromWire("channel_up"))
    assertEquals(PhoneRemoteAction.PLAY_PAUSE, PhoneRemoteAction.fromWire(" play_pause "))
    assertEquals(PhoneRemoteAction.GUIDE, PhoneRemoteAction.fromWire("guide"))
    assertEquals(PhoneRemoteAction.PREVIOUS, PhoneRemoteAction.fromWire("previous"))
    assertEquals(PhoneRemoteAction.NEXT, PhoneRemoteAction.fromWire("next"))
    assertEquals(PhoneRemoteAction.RED, PhoneRemoteAction.fromWire("red"))
    assertEquals(PhoneRemoteAction.GREEN, PhoneRemoteAction.fromWire("green"))
    assertEquals(PhoneRemoteAction.YELLOW, PhoneRemoteAction.fromWire("yellow"))
    assertEquals(PhoneRemoteAction.BLUE, PhoneRemoteAction.fromWire("blue"))
    assertEquals(PhoneRemoteAction.BOOKMARK, PhoneRemoteAction.fromWire("bookmark"))
    assertEquals(PhoneRemoteAction.BACKSPACE, PhoneRemoteAction.fromWire("backspace"))
    assertNull(PhoneRemoteAction.fromWire("power"))
}
```

- [ ] **Step 2: Run test to verify it fails**

Run through CI: push and check `./gradlew testDebugUnitTest assembleRelease --no-daemon` fails with unresolved references to new enum entries.
Expected: FAIL at compile/test on new actions.

- [ ] **Step 3: Implement enum entries and key dispatch**

Add the nine entries to `PhoneRemoteAction` with the exact wire strings above. In `MainActivity.handlePhoneRemoteAction` map:
- `GUIDE -> KeyEvent.KEYCODE_GUIDE`
- `PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS`
- `NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT`
- `RED -> KeyEvent.KEYCODE_PROG_RED`
- `GREEN -> KeyEvent.KEYCODE_PROG_GREEN`
- `YELLOW -> KeyEvent.KEYCODE_PROG_YELLOW`
- `BLUE -> KeyEvent.KEYCODE_PROG_BLUE`
- `BOOKMARK -> KeyEvent.KEYCODE_BOOKMARK`
- `BACKSPACE -> KeyEvent.KEYCODE_DEL`

- [ ] **Step 4: Run tests to verify they pass**

Run CI command above. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt
git commit -m "feat(v72): add missing remote keys and backspace action"
```

### Task 2: Text endpoint and focused-field injection

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt`
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt`

**Interfaces:**
- Consumes: `PhoneRemoteServer` constructor; `JarvisViewModel.setPhoneRemoteHandler`.
- Produces: `PhoneRemoteServer(..., onText: (String) -> Unit = {})`; `POST /r/<token>/text`; `JarvisViewModel.setPhoneRemoteTextHandler(handler: ((String) -> Unit)?)`; `MainActivity.handlePhoneRemoteText(text: String)`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test
fun sendsTextToFocusedFieldAndValidatesInput() {
    val received = AtomicReference<String?>(null)
    val server = PhoneRemoteServer(
        bindAddress = InetAddress.getByName("127.0.0.1"),
        fixedToken = "text-token",
        onAction = { },
        onText = { received.set(it) },
    )
    val session = server.start()
    try {
        val resolved = session!!
        val payload = "Căutare: http://x/y?a=1&b=2"
        val (okCode, okBody) = request(
            "POST",
            resolved.url + "/text",
            body = payload,
            contentType = "text/plain; charset=utf-8",
        )
        assertEquals(200, okCode)
        assertEquals("ok", okBody)
        assertEquals(payload, received.get())
        val (emptyCode, _) = request("POST", resolved.url + "/text", body = "", contentType = "text/plain")
        assertEquals(400, emptyCode)
        val (longCode, _) = request("POST", resolved.url + "/text", body = "x".repeat(4097), contentType = "text/plain")
        assertEquals(400, longCode)
        val (methodCode, _) = request("GET", resolved.url + "/text")
        assertEquals(405, methodCode)
        val (wrongTokenCode, _) = request(
            "POST",
            "http://127.0.0.1:${resolved.port}/r/wrong/text",
            body = "hello",
            contentType = "text/plain",
        )
        assertEquals(404, wrongTokenCode)
        assertEquals(payload, received.get())
    } finally {
        server.stop()
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run CI. Expected: FAIL on missing `onText` parameter and `/text` endpoint.

- [ ] **Step 3: Implement server endpoint and handlers**

- Add `onText: (String) -> Unit = {}` to `PhoneRemoteServer` constructor.
- In `handleClient`, handle `POST "$basePath/text"` before the 405 fallback: reject `request.body.isBlank()` or `request.body.length > MAX_TEXT_CHARS` (4096) with 400 and localized `AppMessages.t`; otherwise call `onText(request.body)` and respond `200 ok`.
- Add `MAX_TEXT_CHARS = 4096` to companion.
- In `JarvisViewModel`, add `private var phoneRemoteTextHandler: ((String) -> Unit)? = null`, `fun setPhoneRemoteTextHandler(handler: ((String) -> Unit)?)`, and pass `onText = { text -> phoneRemoteTextHandler?.invoke(text) }` when constructing `PhoneRemoteServer`.
- In `MainActivity`, register the text handler beside the action handler and clear it in `onDestroy`. Implement `handlePhoneRemoteText(text: String)` on the UI thread: try `currentFocus?.onCreateInputConnection(EditorInfo())?.commitText(text, 1)`, and if unavailable/false, fall back to `KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())` dispatched with `dispatchKeyEvent`. Do not log `text`.

- [ ] **Step 4: Run tests to verify they pass**

Run CI command above. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt android-native/app/src/main/java/com/jarvis/iptv/data/settings/RemoteControlSettings.kt android-native/app/src/main/java/com/jarvis/iptv/ui/JarvisViewModel.kt android-native/app/src/main/java/com/jarvis/iptv/MainActivity.kt android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt
git commit -m "feat(v72): send phone text to focused TV field"
```

### Task 3: Phone remote page design and controls

**Files:**
- Modify: `android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt`
- Test: `android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt`

**Interfaces:**
- Consumes: all `PhoneRemoteAction` wire values and `/text` endpoint.
- Produces: served HTML containing controls for every remote action, keyboard panel, collapsible `<details>` LAN settings.

- [ ] **Step 1: Write the failing HTML test**

```kotlin
@Test
fun pageIncludesAllRemoteKeysKeyboardAndCollapsedSettings() {
    val server = PhoneRemoteServer(
        bindAddress = InetAddress.getByName("127.0.0.1"),
        fixedToken = "page-token",
        onAction = { },
    )
    val session = server.start()
    try {
        val resolved = session!!
        val (code, page) = request("GET", resolved.url)
        assertEquals(200, code)
        listOf(
            "home", "guide", "menu", "info", "bookmark",
            "up", "down", "left", "right", "ok", "back",
            "rewind", "previous", "play_pause", "next", "forward",
            "channel_up", "channel_down", "volume_up", "volume_down", "mute",
            "red", "green", "yellow", "blue", "backspace",
        ).forEach { action ->
            assertTrue("missing action $action", page.contains("data-action=\"$action\""))
        }
        assertTrue(page.contains("id=\"remote-text\""))
        assertTrue(page.contains("id=\"remote-send\""))
        assertTrue(page.contains("id=\"remote-backspace\""))
        assertTrue(page.contains("autocapitalize=\"none\""))
        assertTrue(page.contains("<details"))
        assertTrue(page.contains("settings/export"))
        assertTrue(page.contains("settings/import"))
        assertTrue(!page.contains("<details open"))
    } finally {
        server.stop()
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run CI. Expected: FAIL because missing data-action values/keyboard/settings `<details>`.

- [ ] **Step 3: Rebuild the served page HTML/CSS/JS**

In `remotePage` and `htmlShell`:
- Add labels via `AppMessages.t` for Guide/Ghid, Previous/Anterior, Next/Următor, Red/Roșu, Green/Verde, Yellow/Galben, Blue/Albastru, Bookmark/Marcaj, Backspace, keyboard placeholder, Send/Trimite, text sent/error messages.
- Render top row with home/guide/menu/info/bookmark; D-pad; media row rewind/previous/play_pause/next/forward; channel+volume row; colored color buttons with distinct backgrounds.
- Add keyboard panel `<input id="remote-text">` with `autocapitalize="none" autocorrect="off" autocomplete="off" spellcheck="false"`, `<button id="remote-send">`, `<button id="remote-backspace" data-action="backspace">⌫</button>`; JS sends `POST base + '/text'` with `Content-Type: text/plain;charset=UTF-8`, clears input on success, shows short feedback; Enter in input triggers send; action button fetch failures show feedback.
- Convert LAN settings card to `<details class="card"><summary>...</summary> ...` closed by default; keep download link, hidden styled file input with label + selected filename, and status line.
- Keep CSS responsive, dark, no external assets, CSP-compatible inline styles/scripts; preserve `escapeHtml` for all dynamic labels.

- [ ] **Step 4: Run tests to verify they pass**

Run CI command above. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android-native/app/src/main/java/com/jarvis/iptv/data/remote/PhoneRemoteServer.kt android-native/app/src/test/java/com/jarvis/iptv/data/remote/PhoneRemoteServerTest.kt
git commit -m "feat(v72): redesign phone remote page with keyboard and missing keys"
```

### Task 4: Final verification and device smoke test

**Files:**
- No source changes unless verification fails.

- [ ] **Step 1: Verify clean tree and green CI**

Run CI after final push; check `./gradlew testDebugUnitTest assembleRelease --no-daemon` passes.

- [ ] **Step 2: Download release APK, install on TV and phone**

Download workflow artifact, copy to `~/9remote-uploads/opencode/jarvis-iptv-70.0.0-v72-<sha>.apk`, install with `adb -s <device> install -r --no-streaming` on `192.168.0.13:5555` and `emulator-5554`, launch via `am start -n com.jarvis.iptv/.MainActivity`, check pid/version/no FATAL EXCEPTION.

- [ ] **Step 3: Open GitHub PR for `feat/v72-phone-remote`, run Suricode scan after push, report to user for phone browser verification**
