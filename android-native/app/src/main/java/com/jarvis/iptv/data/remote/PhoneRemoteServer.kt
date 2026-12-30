package com.jarvis.iptv.data.remote

import com.jarvis.iptv.util.AppMessages
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

enum class PhoneRemoteAction(val wire: String) {
    UP("up"),
    DOWN("down"),
    LEFT("left"),
    RIGHT("right"),
    OK("ok"),
    BACK("back"),
    HOME("home"),
    MENU("menu"),
    INFO("info"),
    GUIDE("guide"),
    PLAY_PAUSE("play_pause"),
    REWIND("rewind"),
    FORWARD("forward"),
    PREVIOUS("previous"),
    NEXT("next"),
    CHANNEL_UP("channel_up"),
    CHANNEL_DOWN("channel_down"),
    VOLUME_UP("volume_up"),
    VOLUME_DOWN("volume_down"),
    MUTE("mute"),
    RED("red"),
    GREEN("green"),
    YELLOW("yellow"),
    BLUE("blue"),
    BOOKMARK("bookmark"),
    BACKSPACE("backspace");

    companion object {
        fun fromWire(value: String): PhoneRemoteAction? =
            entries.firstOrNull { it.wire == value.trim().lowercase() }
    }
}

data class PhoneRemoteSession(
    val url: String,
    val host: String,
    val port: Int,
    val token: String,
    val expiresAtMs: Long,
)

/**
 * LAN HTTP server for the phone browser remote. The QR/URL on TV contains a random token
 * that scopes every request. Besides remote buttons, the page can download/upload a
 * portable settings JSON over the local network.
 */
class PhoneRemoteServer(
    private val bindAddress: InetAddress? = null,
    private val fixedPort: Int = 0,
    private val fixedToken: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sessionTtlMs: Long = DEFAULT_SESSION_TTL_MS,
    private val settingsExport: () -> String = { "{}" },
    private val onImportSettings: (String) -> String? = { "Settings transfer unavailable" },
    private val onAction: (PhoneRemoteAction) -> Unit,
    private val onText: (String) -> Unit = {},
) {
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    @Volatile
    private var expiresAtMs: Long = 0L
    @Volatile
    private var stopped = false

    fun start(): PhoneRemoteSession? {
        if (serverSocket != null) return null
        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(bindAddress ?: InetAddress.getByName("0.0.0.0"), fixedPort))
            }
        } catch (_: IOException) {
            return null
        }
        val host = if (bindAddress != null && !bindAddress.isAnyLocalAddress) {
            bindAddress.hostAddress
        } else {
            PhoneListServer.lanIpv4Address()
        }
        if (host.isNullOrBlank()) {
            runCatching { socket.close() }
            return null
        }
        val token = fixedToken ?: randomToken()
        val expiry = clock() + sessionTtlMs.coerceAtLeast(1_000L)
        serverSocket = socket
        expiresAtMs = expiry
        stopped = false
        val session = PhoneRemoteSession(
            url = "http://$host:${socket.localPort}/r/$token",
            host = host,
            port = socket.localPort,
            token = token,
            expiresAtMs = expiry,
        )
        acceptThread = Thread({ acceptLoop(socket, token) }, "jarvis-phone-remote").apply {
            isDaemon = true
            start()
        }
        return session
    }

    fun stop() {
        stopped = true
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun acceptLoop(socket: ServerSocket, token: String) {
        try {
            while (!stopped) {
                val client = try {
                    socket.accept()
                } catch (_: IOException) {
                    break
                }
                runCatching { client.use { handleClient(it, token) } }
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun handleClient(client: Socket, token: String) {
        client.soTimeout = CLIENT_TIMEOUT_MS
        val request = readRequest(client.getInputStream()) ?: return
        if (clock() > expiresAtMs) {
            respondText(client, 404, AppMessages.t("Remote session expired.", "Sesiunea telecomenzii a expirat."))
            return
        }
        val basePath = "/r/$token"
        val path = request.target.substringBefore('?')
        val isBase = path == basePath || path == "$basePath/"
        if (!isBase && !path.startsWith("$basePath/")) {
            respondText(client, 404, "404")
            return
        }
        if (request.method == "GET" && isBase) {
            respondHtml(client, 200, remotePage(token))
            return
        }
        if (request.method == "POST" && path == "$basePath/action") {
            val fields = parseForm(request.body)
            val action = PhoneRemoteAction.fromWire(fields["action"].orEmpty())
            if (action == null) {
                respondText(client, 400, AppMessages.t("Unknown remote action.", "Acțiune necunoscută."))
                return
            }
            onAction(action)
            respondText(client, 200, "ok")
            return
        }
        if (request.method == "POST" && path == "$basePath/text") {
            val text = request.body
            when {
                text.isBlank() -> respondText(
                    client,
                    400,
                    AppMessages.t("Text is empty.", "Textul este gol."),
                )
                text.length > MAX_TEXT_CHARS -> respondText(
                    client,
                    400,
                    AppMessages.t("Text is too long.", "Textul este prea lung."),
                )
                else -> {
                    if (runCatching { onText(text) }.isSuccess) {
                        respondText(client, 200, "ok")
                    } else {
                        respondText(
                            client,
                            500,
                            AppMessages.t("Text could not be sent.", "Textul nu a putut fi trimis."),
                        )
                    }
                }
            }
            return
        }
        if (request.method == "GET" && path == "$basePath/settings/export") {
            respondDownload(client, 200, settingsExport(), "jarvis-settings.json")
            return
        }
        if (request.method == "POST" && path == "$basePath/settings/import") {
            if (request.body.isBlank()) {
                respondText(client, 400, AppMessages.t("Settings file is empty.", "Fișierul de setări este gol."))
                return
            }
            val error = onImportSettings(request.body)
            if (error == null) {
                respondText(client, 200, AppMessages.t("Settings imported.", "Setările au fost importate."))
            } else {
                respondText(client, 400, error)
            }
            return
        }
        respondText(client, 405, "405")
    }

    private data class HttpRequest(
        val method: String,
        val target: String,
        val body: String,
    )

    private fun readRequest(input: InputStream): HttpRequest? {
        val header = ByteArrayOutputStream()
        var state = 0
        while (state < 4) {
            val b = input.read()
            if (b < 0) return null
            header.write(b)
            if (header.size() > MAX_HEADER_BYTES) return null
            state = when {
                b == '\r'.code && (state == 0 || state == 2) -> state + 1
                b == '\n'.code && (state == 1 || state == 3) -> state + 1
                b == '\r'.code -> 1
                else -> 0
            }
        }
        val head = header.toByteArray().toString(Charsets.ISO_8859_1)
        val lines = head.split("\r\n")
        val parts = lines.firstOrNull()?.split(' ') ?: return null
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]
        val contentLength = lines.drop(1)
            .firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.toIntOrNull()
            ?: 0
        if (contentLength < 0 || contentLength > MAX_BODY_BYTES) return null
        val bodyBytes = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val count = input.read(bodyBytes, read, contentLength - read)
            if (count <= 0) break
            read += count
        }
        if (read != contentLength) return null
        val body = bodyBytes.copyOf(read).toString(Charsets.UTF_8)
        return HttpRequest(method, target, body)
    }

    private fun parseForm(body: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        if (body.isBlank()) return result
        for (part in body.split('&')) {
            if (part.isEmpty()) continue
            val index = part.indexOf('=')
            val rawKey = if (index >= 0) part.substring(0, index) else part
            val rawValue = if (index >= 0) part.substring(index + 1) else ""
            val key = runCatching { URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
            val value = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
            result[key] = value
        }
        return result
    }

    private fun respondHtml(client: Socket, status: Int, html: String) {
        respond(client, status, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun respondText(client: Socket, status: Int, text: String) {
        respond(client, status, "text/plain; charset=utf-8", text.toByteArray(Charsets.UTF_8))
    }

    private fun respondDownload(client: Socket, status: Int, json: String, fileName: String) {
        respond(
            client = client,
            status = status,
            contentType = "application/json; charset=utf-8",
            bytes = json.toByteArray(Charsets.UTF_8),
            extraHeaders = listOf(
                "Content-Disposition" to "attachment; filename=\"$fileName\"",
            ),
        )
    }

    private fun respond(
        client: Socket,
        status: Int,
        contentType: String,
        bytes: ByteArray,
        extraHeaders: List<Pair<String, String>> = emptyList(),
    ) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            500 -> "Internal Server Error"
            else -> "Error"
        }
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            append("Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'\r\n")
            for ((name, value) in extraHeaders) {
                append(name).append(": ").append(value).append("\r\n")
            }
            append("Connection: close\r\n")
            append("\r\n")
        }
        val output = client.getOutputStream()
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun remotePage(token: String): String {
        val base = "/r/$token"
        val title = escapeHtml(AppMessages.t("Phone remote", "Telecomandă telefon"))
        val hint = escapeHtml(
            AppMessages.t(
                "Connected over your local network. Tap the buttons to control the TV.",
                "Conectat prin rețeaua locală. Apasă butoanele pentru a controla televizorul.",
            ),
        )
        val settingsTitle = escapeHtml(
            AppMessages.t("LAN settings transfer", "Transfer setări prin LAN"),
        )
        val settingsHint = escapeHtml(
            AppMessages.t(
                "Download the TV settings as a JSON file, or upload a settings file from this phone. Parental PIN and reminders stay on each device.",
                "Descarcă setările TV-ului ca fișier JSON sau încarcă un fișier de setări de pe acest telefon. PIN-ul parental și memento-urile rămân pe fiecare dispozitiv.",
            ),
        )
        val downloadLabel = escapeHtml(
            AppMessages.t("Download TV settings", "Descarcă setările TV-ului"),
        )
        val uploadLabel = escapeHtml(
            AppMessages.t("Upload settings from phone (JSON)", "Încarcă setări de pe telefon (JSON)"),
        )
        val uploadProgressJs = escapeJs(AppMessages.t("Uploading…", "Se încarcă…"))
        val uploadFailedJs = escapeJs(AppMessages.t("Upload failed.", "Încărcarea a eșuat."))
        val actionFailedJs = escapeJs(AppMessages.t("Command failed.", "Comanda a eșuat."))
        val textSentJs = escapeJs(AppMessages.t("Text sent to TV.", "Textul a fost trimis pe TV."))
        val textEmptyJs = escapeJs(AppMessages.t("Type something first.", "Scrie mai întâi ceva."))
        val textFailedJs = escapeJs(AppMessages.t("Text failed.", "Trimiterea textului a eșuat."))
        val noFileLabel = escapeHtml(AppMessages.t("No file chosen", "Nu ai ales niciun fișier"))
        val noFileJs = escapeJs(AppMessages.t("No file chosen", "Nu ai ales niciun fișier"))
        val labelHome = escapeHtml(AppMessages.t("Home", "Acasă"))
        val labelBack = escapeHtml(AppMessages.t("Back", "Înapoi"))
        val labelMenu = escapeHtml(AppMessages.t("Menu", "Meniu"))
        val labelInfo = escapeHtml(AppMessages.t("Info", "Info"))
        val labelGuide = escapeHtml(AppMessages.t("Guide", "Ghid"))
        val labelBookmark = escapeHtml(AppMessages.t("Bookmark", "Marcaj"))
        val labelPlay = escapeHtml(AppMessages.t("Play / Pause", "Redare / Pauză"))
        val labelPrevious = escapeHtml(AppMessages.t("Previous", "Anterior"))
        val labelNext = escapeHtml(AppMessages.t("Next", "Următor"))
        val labelMute = escapeHtml(AppMessages.t("Mute", "Mut"))
        val labelChannelUp = escapeHtml(AppMessages.t("CH +", "Can +"))
        val labelChannelDown = escapeHtml(AppMessages.t("CH -", "Can -"))
        val labelVolumeUp = escapeHtml(AppMessages.t("Vol +", "Vol +"))
        val labelVolumeDown = escapeHtml(AppMessages.t("Vol -", "Vol -"))
        val labelRed = escapeHtml(AppMessages.t("Red", "Roșu"))
        val labelGreen = escapeHtml(AppMessages.t("Green", "Verde"))
        val labelYellow = escapeHtml(AppMessages.t("Yellow", "Galben"))
        val labelBlue = escapeHtml(AppMessages.t("Blue", "Albastru"))
        val keyboardTitle = escapeHtml(AppMessages.t("Keyboard", "Tastatură"))
        val textPlaceholder = escapeHtml(AppMessages.t("Type on TV…", "Scrie pe TV…"))
        val sendLabel = escapeHtml(AppMessages.t("Send", "Trimite"))
        val backspaceLabel = escapeHtml(AppMessages.t("Backspace", "Șterge ultimul caracter"))
        val body = """
            <header class="hero">
              <h1>$title</h1>
              <p class="hint">$hint</p>
            </header>
            <section class="card keyboard">
              <h2>$keyboardTitle</h2>
              <div class="keyboard-row">
                <input id="remote-text" type="text" placeholder="$textPlaceholder" maxlength="4096" autocomplete="off" autocapitalize="none" autocorrect="off" spellcheck="false" enterkeyhint="send" aria-label="$textPlaceholder">
                <button id="remote-send" type="button" class="primary">$sendLabel</button>
                <button id="remote-backspace" type="button" class="icon" data-action="backspace" aria-label="$backspaceLabel" title="$backspaceLabel">⌫</button>
              </div>
              <div id="remote-status" class="status" role="status" aria-live="polite"></div>
            </section>
            <section class="remote-panel" aria-label="$title">
              <div class="row top">
                <button type="button" class="small" data-action="home">$labelHome</button>
                <button type="button" class="small" data-action="back">$labelBack</button>
                <button type="button" class="small" data-action="menu">$labelMenu</button>
                <button type="button" class="small" data-action="info">$labelInfo</button>
              </div>
              <div class="row extras">
                <button type="button" class="small" data-action="guide">$labelGuide</button>
                <button type="button" class="small" data-action="bookmark">$labelBookmark</button>
              </div>
              <div class="dpad">
                <span></span>
                <button type="button" data-action="up">▲</button>
                <span></span>
                <button type="button" data-action="left">◀</button>
                <button type="button" class="ok" data-action="ok">OK</button>
                <button type="button" data-action="right">▶</button>
                <span></span>
                <button type="button" data-action="down">▼</button>
                <span></span>
              </div>
              <div class="row media">
                <button type="button" data-action="rewind" aria-label="Rewind">⏪</button>
                <button type="button" data-action="previous">$labelPrevious</button>
                <button type="button" data-action="play_pause">$labelPlay</button>
                <button type="button" data-action="next">$labelNext</button>
                <button type="button" data-action="forward" aria-label="Forward">⏩</button>
              </div>
              <div class="row compact">
                <button type="button" data-action="channel_down">$labelChannelDown</button>
                <button type="button" data-action="channel_up">$labelChannelUp</button>
                <button type="button" data-action="volume_down">$labelVolumeDown</button>
                <button type="button" data-action="volume_up">$labelVolumeUp</button>
                <button type="button" data-action="mute">$labelMute</button>
              </div>
              <div class="row colors">
                <button type="button" class="color red" data-action="red">$labelRed</button>
                <button type="button" class="color green" data-action="green">$labelGreen</button>
                <button type="button" class="color yellow" data-action="yellow">$labelYellow</button>
                <button type="button" class="color blue" data-action="blue">$labelBlue</button>
              </div>
            </section>
            <details class="card settings">
              <summary>$settingsTitle</summary>
              <div class="details-body">
                <p class="hint">$settingsHint</p>
                <a class="download" href="$base/settings/export" download="jarvis-settings.json">$downloadLabel</a>
                <label class="upload-label" for="settings-file">$uploadLabel</label>
                <input id="settings-file" type="file" accept="application/json,.json">
                <div id="settings-file-name" class="file-name">$noFileLabel</div>
                <div id="transfer-status" class="status" role="status" aria-live="polite"></div>
              </div>
            </details>
            <script>
              (function () {
                var base = '$base';
                var actionFailed = '$actionFailedJs';
                var uploadProgress = '$uploadProgressJs';
                var uploadFailed = '$uploadFailedJs';
                var textSent = '$textSentJs';
                var textEmpty = '$textEmptyJs';
                var textFailed = '$textFailedJs';
                var noFile = '$noFileJs';
                var remoteStatus = document.getElementById('remote-status');
                var transferStatus = document.getElementById('transfer-status');
                var remoteTimer = 0;
                function showStatus(node, text, error) {
                  if (!node) return;
                  node.textContent = text;
                  node.className = 'status' + (error ? ' error' : '');
                }
                function showRemote(text, error) {
                  showStatus(remoteStatus, text, error);
                  if (remoteTimer) clearTimeout(remoteTimer);
                  remoteTimer = setTimeout(function () {
                    showStatus(remoteStatus, '', false);
                  }, 2500);
                }
                function flashTransfer(text, error) {
                  showStatus(transferStatus, text, error);
                }
                function send(action) {
                  fetch(base + '/action', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
                    body: 'action=' + encodeURIComponent(action)
                  }).then(function (res) {
                    if (!res.ok) showRemote(actionFailed, true);
                  }).catch(function () {
                    showRemote(actionFailed, true);
                  });
                }
                var buttons = document.querySelectorAll('[data-action]');
                for (var i = 0; i < buttons.length; i++) {
                  buttons[i].addEventListener('click', function (event) {
                    event.preventDefault();
                    send(this.getAttribute('data-action'));
                  });
                }
                var textInput = document.getElementById('remote-text');
                var sendButton = document.getElementById('remote-send');
                function sendText() {
                  if (!textInput) return;
                  var text = textInput.value;
                  if (!text || !text.trim()) {
                    showRemote(textEmpty, true);
                    return;
                  }
                  fetch(base + '/text', {
                    method: 'POST',
                    headers: { 'Content-Type': 'text/plain;charset=UTF-8' },
                    body: text
                  }).then(function (res) {
                    if (!res.ok) throw new Error('failed');
                    textInput.value = '';
                    showRemote(textSent, false);
                  }).catch(function () {
                    showRemote(textFailed, true);
                  });
                }
                if (sendButton) sendButton.addEventListener('click', sendText);
                if (textInput) {
                  textInput.addEventListener('keydown', function (event) {
                    if (event.key === 'Enter') {
                      event.preventDefault();
                      sendText();
                    }
                  });
                }
                var fileInput = document.getElementById('settings-file');
                var fileName = document.getElementById('settings-file-name');
                if (fileInput) {
                  fileInput.addEventListener('change', function () {
                    var file = fileInput.files && fileInput.files[0];
                    if (!file) {
                      if (fileName) fileName.textContent = noFile;
                      return;
                    }
                    if (fileName) fileName.textContent = file.name;
                    flashTransfer(uploadProgress, false);
                    file.text().then(function (text) {
                      return fetch(base + '/settings/import', {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: text
                      });
                    }).then(function (res) {
                      return res.text();
                    }).then(function (message) {
                      flashTransfer(message, false);
                      fileInput.value = '';
                      if (fileName) fileName.textContent = noFile;
                    }).catch(function () {
                      flashTransfer(uploadFailed, true);
                    });
                  });
                }
              })();
            </script>
        """.trimIndent()
        return htmlShell(title, body)
    }

    private fun htmlShell(title: String, body: String): String = """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
          <title>${escapeHtml(title)}</title>
          <style>
            :root { color-scheme: dark; }
            * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
            body { margin: 0; padding: 14px; background: #0b0f16; color: #f4f7fb; font-family: system-ui, sans-serif; }
            main { max-width: 540px; margin: 0 auto; }
            h1 { font-size: 22px; margin: 0 0 4px; }
            h2 { font-size: 15px; margin: 0 0 8px; }
            .hint { color: #aeb8c8; font-size: 13px; line-height: 1.45; margin: 0 0 10px; }
            .card { margin-top: 14px; padding: 14px; border-radius: 16px; background: #111a27; border: 1px solid #263244; }
            .keyboard { margin-top: 14px; }
            .keyboard-row { display: flex; gap: 8px; align-items: stretch; }
            input[type=text] { flex: 1; min-width: 0; border: 1px solid #334155; border-radius: 12px; background: #0d1521; color: #fff; font-size: 16px; padding: 12px; outline: none; }
            input[type=text]:focus { border-color: #3974f4; box-shadow: 0 0 0 2px rgba(57, 116, 244, 0.25); }
            button, .download, .upload-label { border: 0; border-radius: 14px; background: #1e293b; color: #fff; font-size: 14px; font-weight: 700; padding: 14px 8px; cursor: pointer; text-align: center; text-decoration: none; }
            button { flex: 1; }
            .keyboard-row button { flex: 0 0 auto; padding: 12px 14px; }
            .keyboard-row .primary { background: #3974f4; }
            .keyboard-row .icon { background: #334155; min-width: 48px; font-size: 18px; }
            button:active, .download:active { transform: scale(0.97); background: #334155; }
            .primary:active { background: #2b5fd6; }
            .row { display: flex; gap: 8px; margin-top: 10px; }
            .row.top button, .row.extras button, .row.compact button, .row.media button, .row.colors button { font-size: 12px; padding: 12px 4px; }
            .dpad { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin: 14px 0 4px; }
            .dpad button { height: 66px; font-size: 22px; }
            .dpad .ok { background: #3974f4; }
            .dpad .ok:active { background: #2b5fd6; }
            .row.colors button { color: #fff; }
            .color.red { background: #b91c1c; }
            .color.green { background: #15803d; }
            .color.yellow { background: #ca8a04; color: #111827; }
            .color.blue { background: #1d4ed8; }
            .color.red:active { background: #991b1b; }
            .color.green:active { background: #166534; }
            .color.yellow:active { background: #a16207; color: #111827; }
            .color.blue:active { background: #1e40af; }
            .settings summary { cursor: pointer; font-weight: 700; font-size: 15px; }
            details[open] summary { margin-bottom: 10px; }
            .details-body { min-width: 0; }
            .download { display: block; margin: 8px 0 10px; background: #3974f4; }
            .upload-label { display: block; font-size: 13px; color: #c8d2e0; margin-top: 8px; padding: 12px; background: #1e293b; }
            #settings-file { position: absolute; width: 1px; height: 1px; opacity: 0; pointer-events: none; }
            .file-name { margin-top: 6px; color: #aeb8c8; font-size: 12px; word-break: break-word; }
            .status { margin-top: 8px; color: #b6f5ce; font-size: 12px; min-height: 16px; }
            .status.error { color: #ffb4b4; }
          </style>
        </head>
        <body><main>$body</main></body>
        </html>
    """.trimIndent()

    private fun escapeHtml(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private fun escapeJs(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '\'' -> append("\\'")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '<' -> append("\\x3c")
                else -> append(ch)
            }
        }
    }
    private fun randomToken(): String {
        val bytes = ByteArray(12)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CLIENT_TIMEOUT_MS = 5_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_TEXT_CHARS = 4096
        const val DEFAULT_SESSION_TTL_MS = 60L * 60L * 1000L
    }
}
