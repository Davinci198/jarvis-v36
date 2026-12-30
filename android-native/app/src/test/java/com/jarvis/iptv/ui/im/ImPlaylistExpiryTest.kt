package com.jarvis.iptv.ui.im

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImPlaylistExpiryTest {
    private val dayMs = 86_400_000L

    @Test
    fun exactExpiryInstantIsExpired() {
        val state = playlistExpiryState(1_800_000_000_000L, 1_800_000_000_000L)
        assertTrue(state.expired)
        assertEquals(0, state.daysLeft)
    }

    @Test
    fun oneMillisecondBeforeExpiryIsOneDayLeft() {
        val state = playlistExpiryState(1_800_000_000_001L, 1_800_000_000_000L)
        assertFalse(state.expired)
        assertEquals(1, state.daysLeft)
    }

    @Test
    fun partialDaysRoundUp() {
        val now = 1_800_000_000_000L
        val state = playlistExpiryState(now + 2 * dayMs + 1_000L, now)
        assertFalse(state.expired)
        assertEquals(3, state.daysLeft)
    }

    @Test
    fun pastExpiryIsExpired() {
        val state = playlistExpiryState(1_799_000_000_000L, 1_800_000_000_000L)
        assertTrue(state.expired)
        assertEquals(0, state.daysLeft)
    }

    @Test
    fun farFutureComputesDays() {
        val now = 1_800_000_000_000L
        val state = playlistExpiryState(now + 30 * dayMs, now)
        assertFalse(state.expired)
        assertEquals(30, state.daysLeft)
    }
}
