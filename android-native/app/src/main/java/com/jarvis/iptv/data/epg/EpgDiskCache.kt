package com.jarvis.iptv.data.epg

import java.io.File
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
    private val maxChannels: Int = 500,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(sourceId: String): EpgState? {
        if (!file.exists()) return null
        return try {
            val envelope = json.decodeFromString(EpgCacheEnvelope.serializer(), file.readText())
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
            temp.writeText(json.encodeToString(EpgCacheEnvelope.serializer(), envelope))
            if (!temp.renameTo(file)) temp.delete()
        } catch (_: Exception) {
            // Cache is best-effort; keep the app running if the disk write fails.
        }
    }
}
