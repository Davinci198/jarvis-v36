package com.jarvis.iptv.data.remote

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

        val result = try {
            http.getText(url, headers)
        } catch (error: InterruptedIOException) {
            throw IllegalStateException("Descărcarea playlist-ului a durat prea mult — verifică linkul.", error)
        } catch (error: IOException) {
            throw IllegalStateException(
                "Nu mă pot conecta la URL-ul playlist-ului — verifică linkul și conexiunea.",
                error,
            )
        }

        val text = result.body
        if (!result.ok) {
            val lowerUrl = url.lowercase()
            if (lowerUrl.contains("get.php") && (result.status == 454 || result.status == 512)) {
                throw IllegalStateException(
                    "Playlist-ul a răspuns HTTP ${result.status}. Linkul get.php cere MAC sau autentificare — " +
                        "completează câmpul MAC (M3U cu MAC) sau folosește modul STALKER MAC."
                )
            }
            throw IllegalStateException("Playlist-ul a răspuns HTTP ${result.status}. Verifică linkul M3U.")
        }
        if (text.length > MAX_CHARS) {
            throw IllegalStateException("Playlist-ul M3U este prea mare pentru aplicație.")
        }
        if (!EXTINF_RE.containsMatchIn(text)) {
            val looksHtml = HTML_RE.containsMatchIn(text.take(500))
            throw IllegalStateException(
                if (looksHtml) {
                    "URL-ul a returnat o pagină HTML, nu un playlist M3U. Verifică linkul."
                } else {
                    "Răspunsul nu pare a fi un playlist M3U (#EXTINF lipsește)."
                }
            )
        }
        return text
    }

    companion object {
        private const val MAX_CHARS = 25 * 1024 * 1024
        private val EXTINF_RE = Regex("#EXTINF:", RegexOption.IGNORE_CASE)
        private val HTML_RE = Regex("<html|<!doctype", RegexOption.IGNORE_CASE)
    }
}
