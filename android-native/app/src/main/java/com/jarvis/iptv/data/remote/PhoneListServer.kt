package com.jarvis.iptv.data.remote

import com.jarvis.iptv.util.AppMessages
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom

data class PhoneListPayload(
    val name: String = "",
    val link: String = "",
    val mac: String = "",
    val xtreamHost: String = "",
    val xtreamUser: String = "",
    val xtreamPassword: String = "",
) {
    val hasLink: Boolean get() = link.isNotBlank()
    val hasXtream: Boolean get() = xtreamHost.isNotBlank() && xtreamUser.isNotBlank() && xtreamPassword.isNotBlank()
    val validMac: Boolean get() = mac.isBlank() || MAC_REGEX.matches(mac.trim())
    val validLink: Boolean get() = hasLink && HTTP_URL.matches(link) && validMac
    val validXtream: Boolean get() = !hasLink && hasXtream && HTTP_URL.matches(xtreamHost) && validMac
    val isValid: Boolean get() = validLink || validXtream

    fun normalized(): PhoneListPayload = copy(
        name = name.trim().take(MAX_NAME),
        link = link.trim().take(MAX_URL),
        mac = mac.trim().replace('-', ':').uppercase(),
        xtreamHost = xtreamHost.trim().take(MAX_URL),
        xtreamUser = xtreamUser.trim().take(MAX_CREDENTIAL),
        xtreamPassword = xtreamPassword.trim().take(MAX_CREDENTIAL),
    )

    private companion object {
        const val MAX_NAME = 60
        const val MAX_URL = 2048
        const val MAX_CREDENTIAL = 256
        val HTTP_URL = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)
        val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}$")
    }
}

data class PhoneListSession(
    val url: String,
    val host: String,
    val port: Int,
    val token: String,
)

/**
 * One-shot LAN HTTP server used to receive a playlist URL or Xtream credentials from a phone.
 * The QR code shown on TV points to a page served by this server; the page is only reachable
 * with the random per-session token.
 */
class PhoneListServer(
    private val bindAddress: InetAddress? = null,
    private val fixedPort: Int = 0,
    private val fixedToken: String? = null,
    private val onReceived: (PhoneListPayload) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    @Volatile
    private var delivered = false

    fun start(): PhoneListSession? {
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
            lanIpv4Address()
        }
        if (host.isNullOrBlank()) {
            runCatching { socket.close() }
            return null
        }
        val token = fixedToken ?: randomToken()
        serverSocket = socket
        delivered = false
        val session = PhoneListSession(
            url = "http://$host:${socket.localPort}/r/$token",
            host = host,
            port = socket.localPort,
            token = token,
        )
        acceptThread = Thread({ acceptLoop(socket, token) }, "jarvis-phone-list").apply {
            isDaemon = true
            start()
        }
        return session
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun acceptLoop(socket: ServerSocket, token: String) {
        try {
            while (!delivered) {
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
        val path = request.target.substringBefore('?')
        if (path != "/r/$token" && path != "/r/$token/" && path != "/r/$token/submit") {
            respond(client, 404, simplePage("404"))
            return
        }
        if (request.method == "GET") {
            respond(client, 200, phoneFormPage(token))
            return
        }
        if (request.method != "POST") {
            respond(client, 405, simplePage("405"))
            return
        }
        val fields = parseForm(request.body)
        val rawMac = fields["mac"].orEmpty().trim()
        val payload = PhoneListPayload(
            name = fields["name"].orEmpty(),
            link = fields["link"].orEmpty(),
            mac = rawMac,
            xtreamHost = fields["xhost"].orEmpty(),
            xtreamUser = fields["xuser"].orEmpty(),
            xtreamPassword = fields["xpass"].orEmpty(),
        ).normalized()
        if (!payload.isValid) {
            val error = when {
                !payload.validMac -> AppMessages.t(
                    "The MAC address is invalid (AA:BB:CC:DD:EE:FF).",
                    "Adresa MAC nu este validă (AA:BB:CC:DD:EE:FF).",
                )
                payload.hasLink -> AppMessages.t(
                    "The playlist link must start with http:// or https://.",
                    "Linkul listei trebuie să înceapă cu http:// sau https://.",
                )
                else -> AppMessages.t(
                    "Paste a playlist link or fill in all Xtream fields.",
                    "Lipește un link de listă sau completează toate câmpurile Xtream.",
                )
            }
            respond(client, 400, phoneFormPage(token, payload.copy(mac = rawMac), error))
            return
        }
        respond(client, 200, successPage(payload))
        if (!delivered) {
            delivered = true
            runCatching { serverSocket?.close() }
            onReceived(payload)
        }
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

    private fun respond(client: Socket, status: Int, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            else -> "Error"
        }
        val head = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        val output = client.getOutputStream()
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(bytes)
        output.flush()
    }

    private fun phoneFormPage(
        token: String,
        values: PhoneListPayload? = null,
        error: String? = null,
    ): String {
        val action = "/r/$token/submit"
        val name = escapeHtml(values?.name.orEmpty())
        val link = escapeHtml(values?.link.orEmpty())
        val mac = escapeHtml(values?.mac.orEmpty())
        val xhost = escapeHtml(values?.xtreamHost.orEmpty())
        val xuser = escapeHtml(values?.xtreamUser.orEmpty())
        val xpass = escapeHtml(values?.xtreamPassword.orEmpty())
        val errorBlock = if (error != null) {
            """<div class="error">${escapeHtml(error)}</div>"""
        } else {
            ""
        }
        return htmlShell(
            title = AppMessages.t("Send playlist from phone", "Trimite lista de pe telefon"),
            body = """
                <h1>${escapeHtml(AppMessages.t("Send playlist to TV", "Trimite lista pe TV"))}</h1>
                <p class="hint">${escapeHtml(
                    AppMessages.t(
                        "Paste a playlist link (M3U, MAC/portal link) or fill in Xtream details, then tap Send.",
                        "Lipește un link de listă (M3U, link MAC/portal) sau completează datele Xtream, apoi apasă Trimite.",
                    ),
                )}</p>
                $errorBlock
                <form method="post" action="${escapeHtml(action)}">
                  <label>${escapeHtml(AppMessages.t("Playlist name (optional)", "Nume listă (opțional)"))}</label>
                  <input name="name" maxlength="60" value="$name" placeholder="${escapeHtml(AppMessages.t("List from phone", "Lista de pe telefon"))}">
                  <label>${escapeHtml(AppMessages.t("Playlist link (M3U / MAC / portal)", "Link listă (M3U / MAC / portal)"))}</label>
                  <textarea name="link" rows="4" maxlength="2048" placeholder="http://…/playlist.m3u">$link</textarea>
                  <label>${escapeHtml(AppMessages.t("MAC address (optional)", "Adresă MAC (opțional)"))}</label>
                  <input name="mac" maxlength="17" value="$mac" placeholder="00:1A:79:12:34:56" autocapitalize="characters" autocomplete="off">
                  <div class="or">${escapeHtml(AppMessages.t("or Xtream Codes", "sau Xtream Codes"))}</div>
                  <label>${escapeHtml(AppMessages.t("Xtream server", "Server Xtream"))}</label>
                  <input name="xhost" maxlength="2048" value="$xhost" placeholder="http://server:8080">
                  <label>${escapeHtml(AppMessages.t("Xtream username", "Utilizator Xtream"))}</label>
                  <input name="xuser" maxlength="256" value="$xuser" autocomplete="off">
                  <label>${escapeHtml(AppMessages.t("Xtream password", "Parolă Xtream"))}</label>
                  <input name="xpass" type="password" maxlength="256" value="$xpass" autocomplete="off">
                  <button type="submit">${escapeHtml(AppMessages.t("Send to TV", "Trimite pe TV"))}</button>
                </form>
            """.trimIndent(),
        )
    }

    private fun successPage(payload: PhoneListPayload): String {
        val summary = if (payload.hasLink) {
            AppMessages.t("Playlist link sent.", "Linkul listei a fost trimis.")
        } else {
            AppMessages.t("Xtream details sent.", "Datele Xtream au fost trimise.")
        }
        return htmlShell(
            title = AppMessages.t("Sent", "Trimis"),
            body = """
                <div class="ok">${escapeHtml(summary)}</div>
                <p class="hint">${escapeHtml(
                    AppMessages.t(
                        "You can close this page now.",
                        "Poți închide pagina acum.",
                    ),
                )}</p>
            """.trimIndent(),
        )
    }

    private fun simplePage(message: String): String = htmlShell(
        title = message,
        body = """<p class="hint">${escapeHtml(message)}</p>""",
    )

    private fun htmlShell(title: String, body: String): String = """
        <!doctype html>
        <html lang="ro">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>${escapeHtml(title)}</title>
          <style>
            :root { color-scheme: dark; }
            * { box-sizing: border-box; }
            body { margin: 0; padding: 20px; background: #0b0f16; color: #f4f7fb; font-family: system-ui, sans-serif; }
            main { max-width: 520px; margin: 0 auto; }
            h1 { font-size: 22px; margin: 0 0 8px; }
            .hint { color: #aeb8c8; font-size: 14px; line-height: 1.45; margin: 0 0 16px; }
            label { display: block; margin: 12px 0 6px; font-size: 13px; color: #c8d2e0; }
            input, textarea { width: 100%; padding: 12px; border-radius: 10px; border: 1px solid #334155; background: #121a26; color: #fff; font-size: 16px; }
            textarea { resize: vertical; }
            .or { margin: 18px 0 4px; padding-top: 14px; border-top: 1px solid #263244; color: #8ea0b8; font-size: 13px; text-align: center; }
            button { width: 100%; margin-top: 18px; padding: 14px; border: 0; border-radius: 12px; background: #3974f4; color: #fff; font-size: 17px; font-weight: 700; }
            .error { padding: 12px; border-radius: 10px; background: #421a21; color: #ffb4bd; margin-bottom: 12px; }
            .ok { padding: 14px; border-radius: 10px; background: #173b2b; color: #b6f5ce; font-size: 17px; font-weight: 700; margin-bottom: 12px; }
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

    private fun randomToken(): String {
        val bytes = ByteArray(12)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CLIENT_TIMEOUT_MS = 5_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 8 * 1024

        fun lanIpv4Address(): String? {
            val interfaces = runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            }.getOrDefault(emptyList())
            var fallback: String? = null
            for (ni in interfaces) {
                val usable = runCatching { ni.isUp && !ni.isLoopback && !ni.isVirtual }.getOrDefault(false)
                if (!usable) continue
                val name = ni.name.lowercase()
                val preferred = name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en")
                val addresses = runCatching { ni.inetAddresses.toList() }.getOrDefault(emptyList())
                for (address in addresses) {
                    if (address !is Inet4Address) continue
                    if (address.isLoopbackAddress || address.isLinkLocalAddress || !address.isSiteLocalAddress) continue
                    val ip = address.hostAddress ?: continue
                    if (preferred) return ip
                    if (fallback == null) fallback = ip
                }
            }
            return fallback
        }
    }
}
