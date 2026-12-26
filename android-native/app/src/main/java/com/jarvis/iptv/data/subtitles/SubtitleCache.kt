package com.jarvis.iptv.data.subtitles

import java.io.File
import java.security.MessageDigest

/**
 * Stores downloaded SRT files in UTF-8 under a bounded on-disk cache.
 * File names are deterministic SHA-256 keys over the playback identity.
 */
class SubtitleCache(
    private val dir: File,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    fun cacheKey(
        listId: String?,
        title: String,
        year: Int?,
        season: Int?,
        episode: Int?,
        language: String,
        fileId: String,
    ): String {
        val raw = listOf(
            listId.orEmpty().trim(),
            SubtitleTitle.normalizeForMatch(title),
            year?.toString().orEmpty(),
            season?.toString().orEmpty(),
            episode?.toString().orEmpty(),
            language.trim().lowercase(),
            fileId.trim(),
        ).joinToString("|")
        return sha256(raw)
    }

    fun fileFor(key: String): File = File(dir, "$key.srt")

    fun read(key: String): File? = fileFor(key).takeIf { it.isFile && it.length() > 0L }

    fun write(key: String, content: String): File {
        if (!dir.exists()) dir.mkdirs()
        val target = fileFor(key)
        val tmp = File(dir, "$key.srt.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        prune()
        return target
    }

    fun prune(): Int {
        val files = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".srt") }
            ?.sortedBy { it.lastModified() }
            ?: return 0
        var count = files.size
        var total = files.sumOf { it.length() }
        var deleted = 0
        for (file in files) {
            if (count <= maxFiles && total <= maxBytes) break
            if (count <= 1) break
            val length = file.length()
            if (file.delete()) {
                count -= 1
                total -= length
                deleted += 1
            }
        }
        return deleted
    }

    fun clear() {
        dir.listFiles()?.forEach { if (it.isFile) it.delete() }
    }

    fun list(): List<File> =
        dir.listFiles()?.filter { it.isFile && it.name.endsWith(".srt") }?.sortedBy { it.lastModified() }
            ?: emptyList()

    companion object {
        const val DEFAULT_MAX_FILES = 100
        const val DEFAULT_MAX_BYTES = 20L * 1024 * 1024

        private fun sha256(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xFF
                    append("0123456789abcdef"[value ushr 4])
                    append("0123456789abcdef"[value and 0x0F])
                }
            }
        }
    }
}
