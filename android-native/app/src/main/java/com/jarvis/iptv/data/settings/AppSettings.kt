package com.jarvis.iptv.data.settings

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
) {
    companion object {
        fun idFor(channelId: String, startMs: Long): String = "$channelId|$startMs"
    }
}

@Serializable
data class AppSettings(
    val bufferMs: Int = DEFAULT_BUFFER_MS,
    val aspectMode: String = VideoAspect.FIT.key,
    val liveGroup: String = "",
    val moviesGroup: String = "",
    val seriesGroup: String = "",
    val autoplayNext: Boolean = true,
    val autoReconnect: Boolean = true,
    val backHidesControlsFirst: Boolean = true,
    val autoRefreshHours: Int = 0,
    val lastPlaylistRefreshAtMs: Long = 0L,
    val lastEpgRefreshAtMs: Long = 0L,
    val parentalLockEnabled: Boolean = false,
    val parentalPinHash: String? = null,
    val reminders: List<EpgReminder> = emptyList(),
) {
    val videoAspect: VideoAspect
        get() = VideoAspect.fromKey(aspectMode)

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

    fun hasReminder(channelId: String, startMs: Long): Boolean =
        reminders.any { it.id == EpgReminder.idFor(channelId, startMs) }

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
