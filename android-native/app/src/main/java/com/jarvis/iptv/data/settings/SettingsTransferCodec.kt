package com.jarvis.iptv.data.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
data class SettingsTransferEnvelope(
    val format: String = SettingsTransferCodec.FORMAT,
    val version: Int = SettingsTransferCodec.VERSION,
    val exportedAtMs: Long = 0L,
    val settings: AppSettings = AppSettings(),
)

/**
 * Encodes a portable subset of AppSettings for LAN transfer between devices.
 * Device-specific or sensitive fields (parental PIN, reminders, provider-scoped maps)
 * are stripped on export and never imported.
 */
object SettingsTransferCodec {
    const val FORMAT = "jarvis-settings"
    const val VERSION = 1
    const val MAX_BYTES = 256 * 1024
    private const val MAX_GROUP_CHARS = 200
    private const val MAX_REMOTE_OVERRIDES = 64
    private val LANGUAGE_RE = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8})?$")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun export(settings: AppSettings, nowMs: Long = System.currentTimeMillis()): String {
        val envelope = SettingsTransferEnvelope(
            exportedAtMs = nowMs,
            settings = portable(settings),
        )
        return json.encodeToString(SettingsTransferEnvelope.serializer(), envelope)
    }

    fun import(raw: String, nowMs: Long = System.currentTimeMillis()): Result<AppSettings> {
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return Result.failure(IllegalArgumentException("Settings file is too large"))
        }
        val text = raw.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Settings file is empty"))
        val jsonObject = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject
            ?: return Result.failure(IllegalArgumentException("Invalid settings file"))
        val settings = if (jsonObject.containsKey("format") || jsonObject.containsKey("settings")) {
            val parsed = runCatching {
                json.decodeFromString(SettingsTransferEnvelope.serializer(), text)
            }.getOrNull() ?: return Result.failure(IllegalArgumentException("Invalid settings file"))
            if (parsed.format != FORMAT || parsed.version !in 1..VERSION) {
                return Result.failure(IllegalArgumentException("Unsupported settings file"))
            }
            parsed.settings
        } else {
            runCatching {
                json.decodeFromString(AppSettings.serializer(), text)
            }.getOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid settings file"))
        }
        return Result.success(sanitizeImported(settings, nowMs))
    }

    private fun portable(settings: AppSettings): AppSettings = settings.copy(
        liveGroup = settings.liveGroup.take(MAX_GROUP_CHARS),
        moviesGroup = settings.moviesGroup.take(MAX_GROUP_CHARS),
        seriesGroup = settings.seriesGroup.take(MAX_GROUP_CHARS),
        remoteKeyMap = settings.remoteKeyMap
            .filterKeys { key -> RemoteKey.entries.any { it.name == key } }
            .entries
            .take(MAX_REMOTE_OVERRIDES)
            .associate { it.key to it.value },
        epgChannelMap = emptyMap(),
        groupSelections = emptyMap(),
        reminders = emptyList(),
        lastPlaylistRefreshByList = emptyMap(),
        lastEpgRefreshBySource = emptyMap(),
        lastPlaylistRefreshAtMs = 0L,
        lastEpgRefreshAtMs = 0L,
        parentalLockEnabled = false,
        parentalPinHash = null,
        secondaryCacheSelectionManual = false,
        secondaryCacheSlot1Id = "",
        secondaryCacheSlot2Id = "",
        subtitleTextColor = SubtitleStyleSettings.normalizeColorKey(settings.subtitleTextColor),
        subtitleOutline = settings.subtitleOutline,
        subtitleBackground = settings.subtitleBackground,
        subtitleVerticalPosition = SubtitleStyleSettings.normalizePositionKey(settings.subtitleVerticalPosition),
    )

    private fun sanitizeImported(settings: AppSettings, nowMs: Long): AppSettings {
        val language = settings.subtitleLanguage.trim().lowercase()
            .takeIf { LANGUAGE_RE.matches(it) } ?: "ro"
        return settings.copy(
            bufferMs = settings.bufferMs.takeIf { it in AppSettings.BUFFER_CHOICES_MS }
                ?: AppSettings.DEFAULT_BUFFER_MS,
            userAgent = settings.userAgent,
            liveGroup = settings.liveGroup.take(MAX_GROUP_CHARS),
            moviesGroup = settings.moviesGroup.take(MAX_GROUP_CHARS),
            seriesGroup = settings.seriesGroup.take(MAX_GROUP_CHARS),
            subtitleLanguage = language,
            subtitleScalePercent = settings.subtitleScalePercent.coerceIn(-100, 200),
            subtitleTextColor = SubtitleStyleSettings.normalizeColorKey(settings.subtitleTextColor),
            subtitleOutline = settings.subtitleOutline,
            subtitleBackground = settings.subtitleBackground,
            subtitleVerticalPosition = SubtitleStyleSettings.normalizePositionKey(settings.subtitleVerticalPosition),
            seekBackStepMs = PlayerSeekSteps.normalize(settings.seekBackStepMs),
            seekForwardStepMs = PlayerSeekSteps.normalize(settings.seekForwardStepMs),
            recentChannelsLimit = RecentChannels.normalize(settings.recentChannelsLimit),
            remoteKeyMap = settings.remoteKeyMap
                .filterKeys { key -> RemoteKey.entries.any { it.name == key } }
                .entries
                .take(MAX_REMOTE_OVERRIDES)
                .associate { it.key to it.value },
            epgShiftMinutes = EpgShift.normalize(settings.epgShiftMinutes),
            autoRefreshHours = settings.autoRefreshHours
                .takeIf { it in AppSettings.AUTO_REFRESH_CHOICES_HOURS } ?: 0,
            epgChannelMap = emptyMap(),
            groupSelections = emptyMap(),
            reminders = emptyList(),
            lastPlaylistRefreshByList = emptyMap(),
            lastEpgRefreshBySource = emptyMap(),
            lastPlaylistRefreshAtMs = 0L,
            lastEpgRefreshAtMs = 0L,
            parentalLockEnabled = false,
            parentalPinHash = null,
            secondaryCacheSelectionManual = false,
            secondaryCacheSlot1Id = "",
            secondaryCacheSlot2Id = "",
        )
    }
}
