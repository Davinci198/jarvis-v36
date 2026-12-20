package com.jarvis.iptv.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerUrlsTest {
    @Test
    fun maskStreamUrl_masksCredentialsInPathAndSensitiveQuery() {
        val masked = PlayerUrls.maskStreamUrl("http://h:8080/live/user/pass/101.m3u8?token=abc")

        assertTrue(masked.contains("••••"))
        assertFalse(masked.contains("user"))
        assertFalse(masked.contains("pass"))
        assertFalse(masked.contains("token=abc"))
    }

    @Test
    fun maskStreamUrl_masksUserInfoCredentials() {
        val masked = PlayerUrls.maskStreamUrl("http://u:p@h/stream.ts?x=1")

        assertFalse(masked.contains("u:p"))
    }

    @Test
    fun maskStreamUrl_keepsSimpleUrlReadable() {
        val url = "http://example.com/stream.ts"

        assertEquals(url, PlayerUrls.maskStreamUrl(url))
    }

    @Test
    fun maskStreamUrl_keepsLiveUrlWithoutCredentialsReadable() {
        val url = "http://example.com/live/stream/101.m3u8"

        assertEquals(url, PlayerUrls.maskStreamUrl(url))
    }
}
