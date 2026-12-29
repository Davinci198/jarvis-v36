package com.jarvis.iptv.data.epg

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class EpgCacheEnvelope(
    val sourceId: String,
    val savedAtMs: Long,
    val programs: Map<String, List<EpgProgram>>,
)

class EpgDiskCache(
    private val file: File,
    private val maxChannels: Int = 10_000,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(sourceId: String): EpgState? {
        if (!file.exists()) return null
        return try {
            val bytes = file.readBytes()
            val isGzip = bytes.size >= 2 &&
                (bytes[0].toInt() and 0xFF) == 0x1f &&
                (bytes[1].toInt() and 0xFF) == 0x8b
            val text = if (isGzip) {
                GZIPInputStream(ByteArrayInputStream(bytes))
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
            } else {
                // Backwards compatibility with plain JSON cache files.
                String(bytes, Charsets.UTF_8)
            }
            val envelope = json.decodeFromString(EpgCacheEnvelope.serializer(), text)
            if (envelope.sourceId != sourceId) {
                null
            } else {
                val now = System.currentTimeMillis()
                val fresh = envelope.programs.mapValues { (_, programs) ->
                    programs.filter { it.endMs > now }
                }.filterValues { it.isNotEmpty() }
                EpgState(
                    sourceId = sourceId,
                    status = EpgStatus.READY,
                    channelPrograms = fresh,
                    updatedAtMs = envelope.savedAtMs,
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun clear() {
        runCatching { if (file.exists()) file.delete() }
    }

    fun save(sourceId: String, programs: Map<String, List<EpgProgram>>, savedAtMs: Long) {
        if (programs.isEmpty()) {
            runCatching { if (file.exists()) file.delete() }
            return
        }
        try {
            val limited = if (programs.size > maxChannels) {
                LinkedHashMap<String, List<EpgProgram>>().apply {
                    var count = 0
                    for ((key, value) in programs) {
                        if (count >= maxChannels) break
                        put(key, value)
                        count += 1
                    }
                }
            } else {
                programs
            }
            val envelope = EpgCacheEnvelope(sourceId = sourceId, savedAtMs = savedAtMs, programs = limited)
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            val payload = json.encodeToString(EpgCacheEnvelope.serializer(), envelope)
                .toByteArray(Charsets.UTF_8)
            GZIPOutputStream(FileOutputStream(temp)).use { out ->
                out.write(payload)
            }
            if (!temp.renameTo(file)) temp.delete()
        } catch (_: Exception) {
            // Cache is best-effort; keep the app running if the disk write fails.
        }
    }
}
