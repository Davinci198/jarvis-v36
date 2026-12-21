package com.jarvis.iptv.data.remote

import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import java.io.IOException
import java.io.InterruptedIOException

interface M3uRemote {
    suspend fun fetch(url: String, mac: String?): String
}

class M3uClient(private val http: HttpFetcher) : M3uRemote {
    override suspend fun fetch(url: String, mac: String?): String {
        val effectiveMac = if (!mac.isNullOrBlank()) MacUtils.normalize(mac) else MacUtils.detectFromUrl(url)
        val headers = mutableMapOf("Accept" to "*/*")
        if (effectiveMac != null) headers.putAll(http.buildMagHeaders(url, effectiveMac))
        JarvisLog.i(
            "M3U fetch start url=${UrlSafety.maskUrl(url)} magHeaders=${effectiveMac != null}"
        )

        val result = try {
            http.getText(url, headers)
        } catch (error: InterruptedIOException) {
            JarvisLog.e("M3U fetch timeout", error)
            throw IllegalStateException(AppMessages.t("Downloading the playlist took too long — check the link.", "Descărcarea playlist-ului a durat prea mult — verifică linkul."), error)
        } catch (error: IOException) {
            JarvisLog.e("M3U fetch io failure", error)
            throw IllegalStateException(
                AppMessages.t("Cannot connect to the playlist URL — check the link and your connection.", "Nu mă pot conecta la URL-ul playlist-ului — verifică linkul și conexiunea."),
                error,
            )
        }

        val text = result.body
        if (!result.ok) {
            JarvisLog.w("M3U fetch HTTP ${result.status} url=${UrlSafety.maskUrl(url)}")
            val lowerUrl = url.lowercase()
            if (lowerUrl.contains("get.php") && (result.status == 454 || result.status == 512)) {
                throw IllegalStateException(
                    AppMessages.t(
                        "Playlist returned HTTP ${result.status}. The get.php link requires a MAC or authentication — " +
                            "fill in the MAC field (M3U with MAC) or use STALKER MAC mode.",
                        "Playlist-ul a răspuns HTTP ${result.status}. Linkul get.php cere MAC sau autentificare — " +
                            "completează câmpul MAC (M3U cu MAC) sau folosește modul STALKER MAC.",
                    )
                )
            }
            throw IllegalStateException(
                AppMessages.t(
                    "Playlist returned HTTP ${result.status}. Check the M3U link.",
                    "Playlist-ul a răspuns HTTP ${result.status}. Verifică linkul M3U.",
                )
            )
        }
        if (text.length > MAX_CHARS) {
            JarvisLog.w("M3U fetch rejected: playlist too large (${text.length} chars)")
            throw IllegalStateException(
                AppMessages.t("The M3U playlist is too large for the app.", "Playlist-ul M3U este prea mare pentru aplicație.")
            )
        }
        if (!EXTINF_RE.containsMatchIn(text)) {
            val looksHtml = HTML_RE.containsMatchIn(text.take(500))
            JarvisLog.w("M3U fetch rejected: not a playlist (html=$looksHtml chars=${text.length})")
            throw IllegalStateException(
                if (looksHtml) {
                    AppMessages.t("The URL returned an HTML page, not an M3U playlist. Check the link.", "URL-ul a returnat o pagină HTML, nu un playlist M3U. Verifică linkul.")
                } else {
                    AppMessages.t("The response does not look like an M3U playlist (#EXTINF missing).", "Răspunsul nu pare a fi un playlist M3U (#EXTINF lipsește).")
                }
            )
        }
        JarvisLog.i("M3U fetch ok chars=${text.length}")
        return text
    }

    companion object {
        private const val MAX_CHARS = 25 * 1024 * 1024
        private val EXTINF_RE = Regex("#EXTINF:", RegexOption.IGNORE_CASE)
        private val HTML_RE = Regex("<html|<!doctype", RegexOption.IGNORE_CASE)
    }
}
