package com.jarvis.iptv.data.deeplink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JarvisDeepLinkTest {
    @Test
    fun parsesWatchLinkWithChannelAndList() {
        val parsed = JarvisDeepLink.parse("jarvis://watch?channel=abc%20123&list=list-a")
        assertEquals(
            JarvisDeepLinkRequest(channelId = "abc 123", listId = "list-a", host = "watch"),
            parsed,
        )
    }

    @Test
    fun parsesLiveHostAndIgnoresExtraParams() {
        val parsed = JarvisDeepLink.parse("jarvis://live?foo=bar&channel=ch-9&list=&extra=1#frag")
        assertEquals(JarvisDeepLinkRequest(channelId = "ch-9", listId = null, host = "live"), parsed)
    }

    @Test
    fun rejectsMalformedOrUnsupportedLinks() {
        assertNull(JarvisDeepLink.parse(null))
        assertNull(JarvisDeepLink.parse(""))
        assertNull(JarvisDeepLink.parse("https://watch?channel=abc"))
        assertNull(JarvisDeepLink.parse("jarvis://other?channel=abc"))
        assertNull(JarvisDeepLink.parse("jarvis://watch?list=list-a"))
        assertNull(JarvisDeepLink.parse("jarvis://watch?channel="))
    }

    @Test
    fun buildsRoundTrippableLink() {
        val link = JarvisDeepLink.build("ch/1 & 2", "list b")
        val parsed = JarvisDeepLink.parse(link)
        assertEquals("ch/1 & 2", parsed?.channelId)
        assertEquals("list b", parsed?.listId)
        val withoutList = JarvisDeepLink.build("ch-1", null)
        assertEquals("ch-1", JarvisDeepLink.parse(withoutList)?.channelId)
        assertNull(JarvisDeepLink.parse(withoutList)?.listId)
    }
}
