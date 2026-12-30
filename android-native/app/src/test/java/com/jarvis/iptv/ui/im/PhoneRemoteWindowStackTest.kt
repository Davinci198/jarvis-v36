package com.jarvis.iptv.ui.im

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneRemoteWindowStackTest {
    @Test
    fun topTracksMostRecentlyRegisteredWindow() {
        val stack = PhoneRemoteWindowStack<String>()
        assertNull(stack.top())
        stack.register("activity")
        stack.register("menu")
        assertEquals("menu", stack.top())
        stack.unregister("menu")
        assertEquals("activity", stack.top())
        stack.unregister("activity")
        assertNull(stack.top())
    }

    @Test
    fun registeringSameWindowAgainMovesItToTop() {
        val stack = PhoneRemoteWindowStack<String>()
        stack.register("first")
        stack.register("second")
        stack.register("first")
        assertEquals("first", stack.top())
        stack.unregister("first")
        assertEquals("second", stack.top())
        stack.unregister("unknown")
        assertEquals("second", stack.top())
    }
}
