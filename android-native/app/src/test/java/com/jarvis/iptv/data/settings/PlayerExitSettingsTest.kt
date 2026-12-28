package com.jarvis.iptv.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerExitSettingsTest {
    @Test
    fun defaultsToDisabledToPreserveInstantExit() {
        val settings = AppSettings()
        assertEquals(ExitValidationMode.DISABLED, settings.exitValidation)
        assertEquals(PlayerExitGuard.Decision.ExitNow, PlayerExitGuard.decide(
            mode = settings.exitValidation,
            nowMs = 1_000L,
            lastBackAtMs = 500L,
        ))
    }

    @Test
    fun disabledAlwaysExitsImmediately() {
        assertEquals(
            PlayerExitGuard.Decision.ExitNow,
            PlayerExitGuard.decide(ExitValidationMode.DISABLED, nowMs = 10_000L, lastBackAtMs = null),
        )
        assertEquals(
            PlayerExitGuard.Decision.ExitNow,
            PlayerExitGuard.decide(ExitValidationMode.DISABLED, nowMs = 10_000L, lastBackAtMs = 9_999L),
        )
    }

    @Test
    fun confirmAlwaysAsksForConfirmation() {
        assertEquals(
            PlayerExitGuard.Decision.Confirm,
            PlayerExitGuard.decide(ExitValidationMode.CONFIRM, nowMs = 10_000L, lastBackAtMs = null),
        )
        assertEquals(
            PlayerExitGuard.Decision.Confirm,
            PlayerExitGuard.decide(ExitValidationMode.CONFIRM, nowMs = 10_000L, lastBackAtMs = 9_999L),
        )
    }

    @Test
    fun doubleBackExitsOnlyWithinWindow() {
        val window = PlayerExitGuard.DOUBLE_BACK_WINDOW_MS
        assertEquals(
            PlayerExitGuard.Decision.FirstBack,
            PlayerExitGuard.decide(ExitValidationMode.DOUBLE_BACK, nowMs = 5_000L, lastBackAtMs = null),
        )
        assertEquals(
            PlayerExitGuard.Decision.ExitDoubleBack,
            PlayerExitGuard.decide(ExitValidationMode.DOUBLE_BACK, nowMs = 5_000L + window, lastBackAtMs = 5_000L),
        )
        assertEquals(
            PlayerExitGuard.Decision.ExitDoubleBack,
            PlayerExitGuard.decide(ExitValidationMode.DOUBLE_BACK, nowMs = 5_001L, lastBackAtMs = 5_000L),
        )
        assertEquals(
            PlayerExitGuard.Decision.FirstBack,
            PlayerExitGuard.decide(ExitValidationMode.DOUBLE_BACK, nowMs = 5_001L + window, lastBackAtMs = 5_000L),
        )
        assertEquals(
            PlayerExitGuard.Decision.FirstBack,
            PlayerExitGuard.decide(ExitValidationMode.DOUBLE_BACK, nowMs = 4_000L, lastBackAtMs = 5_000L),
        )
    }

    @Test
    fun modeKeysRoundTrip() {
        assertEquals(ExitValidationMode.DISABLED, ExitValidationMode.fromKey(null))
        assertEquals(ExitValidationMode.DISABLED, ExitValidationMode.fromKey("nope"))
        for (mode in ExitValidationMode.entries) {
            assertEquals(mode, ExitValidationMode.fromKey(mode.key))
            assertEquals(mode, ExitValidationMode.fromKey(mode.key.lowercase()))
        }
        assertEquals(ExitValidationMode.CONFIRM, ExitValidationMode.DISABLED.next())
        assertEquals(ExitValidationMode.DOUBLE_BACK, ExitValidationMode.CONFIRM.next())
        assertEquals(ExitValidationMode.DISABLED, ExitValidationMode.DOUBLE_BACK.next())
    }
}
