package com.jarvis.iptv.data.settings

import kotlinx.serialization.Serializable

/** How the player validates a user-initiated exit (Back / close player). */
@Serializable
enum class ExitValidationMode(val key: String) {
    DISABLED("DISABLED"),
    CONFIRM("CONFIRM"),
    DOUBLE_BACK("DOUBLE_BACK");

    fun next(): ExitValidationMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): ExitValidationMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: DISABLED
    }
}

object PlayerExitGuard {
    const val DOUBLE_BACK_WINDOW_MS = 2_000L

    sealed interface Decision {
        data object ExitNow : Decision
        data object Confirm : Decision
        data object FirstBack : Decision
        data object ExitDoubleBack : Decision
    }

    fun decide(
        mode: ExitValidationMode,
        nowMs: Long,
        lastBackAtMs: Long?,
    ): Decision = when (mode) {
        ExitValidationMode.DISABLED -> Decision.ExitNow
        ExitValidationMode.CONFIRM -> Decision.Confirm
        ExitValidationMode.DOUBLE_BACK -> {
            val withinWindow = lastBackAtMs != null &&
                nowMs >= lastBackAtMs &&
                nowMs - lastBackAtMs <= DOUBLE_BACK_WINDOW_MS
            if (withinWindow) Decision.ExitDoubleBack else Decision.FirstBack
        }
    }
}
