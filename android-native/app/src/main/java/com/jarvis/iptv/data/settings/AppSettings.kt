package com.jarvis.iptv.data.settings

import com.jarvis.iptv.data.epg.EpgSourceUrls
import com.jarvis.iptv.data.model.Channel
import java.security.MessageDigest
import kotlinx.serialization.Serializable

@Serializable
enum class VideoAspect(val key: String, val label: String) {
    FIT("FIT", "Fit"),
    FILL("FILL", "Fill"),
    ZOOM("ZOOM", "Zoom"),
    RATIO_16_9("RATIO_16_9", "16:9"),
    RATIO_4_3("RATIO_4_3", "4:3");

    fun next(): VideoAspect = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): VideoAspect =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: FIT
    }
}

@Serializable
data class EpgReminder(
    val id: String,
    val channelId: String,
    val channelName: String,
    val programTitle: String,
    val startMs: Long,
    val listId: String? = null,
) {
    companion object {
        fun idFor(listId: String?, channelId: String, startMs: Long): String =
            "${listId.orEmpty()}|$channelId|$startMs"
    }
}

@Serializable
data class GroupSelection(
    val live: String = "",
    val movies: String = "",
    val series: String = "",
)

@Serializable
data class AppSettings(
    val bufferMs: Int = DEFAULT_BUFFER_MS,
    val aspectMode: String = VideoAspect.FIT.key,
    val userAgent: UserAgentPreset = UserAgentPreset.DEFAULT,
    val displayMode: DisplayMode = DisplayMode.AUTO,
    val liveGroup: String = "",
    val moviesGroup: String = "",
    val seriesGroup: String = "",
    val autoplayNext: Boolean = true,
    val autoReconnect: Boolean = true,
    val backHidesControlsFirst: Boolean = true,
    val exitValidation: ExitValidationMode = ExitValidationMode.DISABLED,
    val autoStartOnBoot: Boolean = false,
    val accentColor: AppAccent = AppAccent.BLUE,
    val subtitlesEnabled: Boolean = true,
    val subtitleLanguage: String = "ro",
    val subtitleScalePercent: Int = 0,
    val subtitleTextColor: String = SubtitleStyleSettings.DEFAULT_TEXT_COLOR_KEY,
    val subtitleOutline: Boolean = SubtitleStyleSettings.DEFAULT_OUTLINE,
    val subtitleBackground: Boolean = SubtitleStyleSettings.DEFAULT_BACKGROUND,
    val subtitleVerticalPosition: String = SubtitleStyleSettings.DEFAULT_POSITION_KEY,
    val preferDolbyAudio: Boolean = true,
    val seekBackStepMs: Int = PlayerSeekSteps.DEFAULT_MS,
    val seekForwardStepMs: Int = PlayerSeekSteps.DEFAULT_MS,
    val clockVisibility: PlayerClockVisibility = PlayerClockVisibility.ON_ACTIVITY,
    val clockPosition: PlayerClockPosition = PlayerClockPosition.DEFAULT,
    val clockTransparency: PlayerClockTransparency = PlayerClockTransparency.OFF,
    val channelTransition: ChannelTransition = ChannelTransition.BLACK_SCREEN,
    val loadingIndicator: PlayerLoadingIndicator = PlayerLoadingIndicator.BUFFERING_ONLY,
    val programIndicator: ProgramIndicator = ProgramIndicator.DEFAULT,
    val osdStartMenu: PlayerOsdStartMenu = PlayerOsdStartMenu.CONTROLS,
    val hudDuration: PlayerHudDuration = PlayerHudDuration.DEFAULT,
    val osdShowChannels: Boolean = true,
    val osdShowRecent: Boolean = true,
    val osdShowGroups: Boolean = true,
    val recentChannelsLimit: Int = RecentChannels.DEFAULT_LIMIT,
    val remoteKeyMap: Map<String, RemoteAction> = emptyMap(),
    val epgShiftMinutes: Int = 0,
    val epgChannelMap: Map<String, String> = emptyMap(),
    val autoRefreshHours: Int = 0,
    val lastPlaylistRefreshAtMs: Long = 0L,
    val lastEpgRefreshAtMs: Long = 0L,
    val parentalLockEnabled: Boolean = false,
    val parentalPinHash: String? = null,
    val reminders: List<EpgReminder> = emptyList(),
    val autoSwitchOnReminder: Boolean = false,
    val groupSelections: Map<String, GroupSelection> = emptyMap(),
    val lastPlaylistRefreshByList: Map<String, Long> = emptyMap(),
    val lastEpgRefreshBySource: Map<String, Long> = emptyMap(),
    val secondaryCacheSelectionManual: Boolean = false,
    val secondaryCacheSlot1Id: String = "",
    val secondaryCacheSlot2Id: String = "",
) {
    val videoAspect: VideoAspect
        get() = VideoAspect.fromKey(aspectMode)

    val subtitleColor: SubtitleColor
        get() = SubtitleStyleSettings.color(subtitleTextColor)

    val subtitlePosition: SubtitlePosition
        get() = SubtitleStyleSettings.position(subtitleVerticalPosition)

    fun withReminder(reminder: EpgReminder): AppSettings {
        val existing = reminders.firstOrNull { it.id == reminder.id }
        if (existing != null) {
            return copy(reminders = reminders.filterNot { it.id == reminder.id })
        }
        if (reminder.startMs <= System.currentTimeMillis()) return this
        val now = System.currentTimeMillis()
        val next = (reminders.filter { it.startMs > now - 60_000L } + reminder)
            .sortedBy { it.startMs }
            .take(MAX_REMINDERS)
        return copy(reminders = next)
    }

    fun hasReminder(listId: String?, channelId: String, startMs: Long): Boolean =
        reminders.any { it.id == EpgReminder.idFor(listId, channelId, startMs) }

    fun remindersFor(listId: String?): List<EpgReminder> =
        reminders.filter { it.listId == listId }

    fun groupSelectionFor(listId: String?): GroupSelection =
        (if (listId == null) null else groupSelections[listId]) ?: if (groupSelections.isEmpty()) {
            GroupSelection(liveGroup, moviesGroup, seriesGroup)
        } else {
            GroupSelection()
        }

    fun withGroupSelection(listId: String?, selection: GroupSelection): AppSettings =
        if (listId == null) {
            copy(liveGroup = selection.live, moviesGroup = selection.movies, seriesGroup = selection.series)
        } else {
            copy(groupSelections = groupSelections + (listId to selection))
        }

    fun lastPlaylistRefreshFor(listId: String?): Long {
        val value = if (listId == null) null else lastPlaylistRefreshByList[listId]
        return value ?: if (lastPlaylistRefreshByList.isEmpty()) lastPlaylistRefreshAtMs else 0L
    }

    fun lastEpgRefreshFor(sourceId: String?): Long {
        val value = if (sourceId == null) null else lastEpgRefreshBySource[sourceId]
        return value ?: if (lastEpgRefreshBySource.isEmpty()) lastEpgRefreshAtMs else 0L
    }

    fun migrateForProvider(listId: String?, sourceId: String?): AppSettings {
        var result = this
        var changed = false
        if (listId != null) {
            if (listId !in groupSelections && groupSelections.isEmpty()) {
                val sel = GroupSelection(liveGroup, moviesGroup, seriesGroup)
                if (sel != GroupSelection()) {
                    result = result.copy(groupSelections = result.groupSelections + (listId to sel))
                    changed = true
                }
            }
            if (listId !in lastPlaylistRefreshByList && lastPlaylistRefreshByList.isEmpty() && lastPlaylistRefreshAtMs > 0L) {
                result = result.copy(lastPlaylistRefreshByList = result.lastPlaylistRefreshByList + (listId to lastPlaylistRefreshAtMs))
                changed = true
            }
            if (reminders.any { it.listId == null }) {
                val merged = mutableListOf<EpgReminder>()
                val posById = mutableMapOf<String, Int>()
                val legacyById = mutableMapOf<String, Boolean>()
                reminders.forEach { r ->
                    val legacy = r.listId == null
                    val newReminder = if (legacy) {
                        r.copy(listId = listId, id = EpgReminder.idFor(listId, r.channelId, r.startMs))
                    } else {
                        r
                    }
                    val idx = posById[newReminder.id]
                    if (idx == null) {
                        posById[newReminder.id] = merged.size
                        legacyById[newReminder.id] = legacy
                        merged.add(newReminder)
                    } else if (legacyById[newReminder.id] == true && !legacy) {
                        // Prefer the already provider-scoped reminder on id collision.
                        merged[idx] = newReminder
                        legacyById[newReminder.id] = false
                    }
                }
                if (merged != reminders) {
                    result = result.copy(reminders = merged)
                    changed = true
                }
            }
        }
        if (sourceId != null) {
            if (sourceId !in lastEpgRefreshBySource && lastEpgRefreshBySource.isEmpty() && lastEpgRefreshAtMs > 0L) {
                result = result.copy(lastEpgRefreshBySource = result.lastEpgRefreshBySource + (sourceId to lastEpgRefreshAtMs))
                changed = true
            }
        }
        return if (changed) result else this
    }

    fun withoutProvider(listId: String?, sourceId: String?): AppSettings {
        val gs = if (listId == null) groupSelections else groupSelections - listId
        val pl = if (listId == null) lastPlaylistRefreshByList else lastPlaylistRefreshByList - listId
        val es = if (sourceId == null) lastEpgRefreshBySource else lastEpgRefreshBySource - sourceId
        val newReminders = reminders.filterNot { it.listId == listId }
        val newEpgMap = if (sourceId == null) {
            epgChannelMap
        } else {
            epgChannelMap.filterKeys { !it.startsWith("$sourceId|") }
        }
        return copy(
            groupSelections = gs,
            lastPlaylistRefreshByList = pl,
            lastEpgRefreshBySource = es,
            reminders = newReminders,
            epgChannelMap = newEpgMap,
            secondaryCacheSlot1Id = if (secondaryCacheSlot1Id == listId) "" else secondaryCacheSlot1Id,
            secondaryCacheSlot2Id = if (secondaryCacheSlot2Id == listId) "" else secondaryCacheSlot2Id,
        )
    }

    fun retainProviders(listIds: Set<String>, sourceIds: Set<String>): AppSettings {
        return copy(
            groupSelections = groupSelections.filterKeys { it in listIds },
            lastPlaylistRefreshByList = lastPlaylistRefreshByList.filterKeys { it in listIds },
            lastEpgRefreshBySource = lastEpgRefreshBySource.filterKeys { it in sourceIds },
            reminders = reminders.filter { it.listId != null && it.listId in listIds },
            epgChannelMap = epgChannelMap.filterKeys { key ->
                key.substringBefore('|') in sourceIds
            },
            secondaryCacheSlot1Id = secondaryCacheSlot1Id.takeIf { it in listIds }.orEmpty(),
            secondaryCacheSlot2Id = secondaryCacheSlot2Id.takeIf { it in listIds }.orEmpty(),
        )
    }

    fun epgOverrideFor(sourceId: String?, channelId: String): String? =
        epgChannelMap[EpgSourceUrls.epgMapKey(sourceId, channelId)]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun withEpgOverride(sourceId: String?, channelId: String, epgId: String?): AppSettings {
        val key = EpgSourceUrls.epgMapKey(sourceId, channelId)
        val value = epgId?.trim()?.takeIf { it.isNotEmpty() }
        val next = epgChannelMap.toMutableMap()
        if (value == null) next.remove(key) else next[key] = value
        return copy(epgChannelMap = next)
    }

    companion object {
        const val DEFAULT_BUFFER_MS = 30_000
        const val MAX_REMINDERS = 60
        val BUFFER_CHOICES_MS = listOf(15_000, 30_000, 60_000)
        val AUTO_REFRESH_CHOICES_HOURS = listOf(0, 12, 24, 48, 72)
    }
}

object ParentalControl {
    const val PIN_LENGTH = 4
    private const val SALT = "jarvis-parental-v1:"
    private val ADULT_GROUP_WORDS = listOf(
        "adult",
        "xxx",
        "18+",
        "18 plus",
        "erotic",
        "porn",
        "playboy",
        "brazzers",
        "hustler",
        "penthouse",
        "onlyfans",
        "hentai",
        "sex",
        "nude",
    )

    fun isValidPin(pin: String): Boolean =
        pin.length == PIN_LENGTH && pin.all { it.isDigit() }

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((SALT + pin).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank() || !isValidPin(pin)) return false
        val candidate = hashPin(pin)
        if (candidate.length != storedHash.length) return false
        var diff = 0
        for (index in candidate.indices) {
            diff = diff or (candidate[index].code xor storedHash[index].code)
        }
        return diff == 0
    }

    fun isAdultGroup(group: String?): Boolean {
        val normalized = group?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return false
        return ADULT_GROUP_WORDS.any { word ->
            if (word == "sex") {
                normalized == "sex" || normalized.startsWith("sex ") || normalized.endsWith(" sex") ||
                    normalized.contains(" sex") || normalized.contains("sex ")
            } else {
                normalized.contains(word)
            }
        }
    }

    fun isAdultChannel(channel: Channel): Boolean = isAdultGroup(channel.group)
}