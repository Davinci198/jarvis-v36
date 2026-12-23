package com.jarvis.iptv.data.settings

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {
    @Test
    fun parentalPinHashVerifiesOnlyCorrectPin() {
        val hash = ParentalControl.hashPin("1234")
        assertTrue(ParentalControl.verifyPin("1234", hash))
        assertFalse(ParentalControl.verifyPin("4321", hash))
        assertFalse(ParentalControl.verifyPin("123", hash))
        assertFalse(ParentalControl.verifyPin("1234", null))
        assertFalse(ParentalControl.isValidPin("12a4"))
        assertTrue(ParentalControl.isValidPin("0000"))
    }

    @Test
    fun adultGroupsAreDetected() {
        assertTrue(ParentalControl.isAdultGroup("Adult"))
        assertTrue(ParentalControl.isAdultGroup("XXX Movies"))
        assertTrue(ParentalControl.isAdultGroup("18+"))
        assertTrue(ParentalControl.isAdultGroup("Sex"))
        assertTrue(ParentalControl.isAdultGroup("Erotic channels"))
        assertFalse(ParentalControl.isAdultGroup("Sports"))
        assertFalse(ParentalControl.isAdultGroup("News"))
        assertFalse(ParentalControl.isAdultGroup(null))
        val adultChannel = Channel(id = "c1", name = "X", kind = ChannelKind.VOD, group = "XXX")
        val normalChannel = Channel(id = "c2", name = "Y", kind = ChannelKind.VOD, group = "Movies")
        assertTrue(ParentalControl.isAdultChannel(adultChannel))
        assertFalse(ParentalControl.isAdultChannel(normalChannel))
    }

    @Test
    fun remindersToggleAndIgnorePastWhenAdding() {
        val future = System.currentTimeMillis() + 600_000L
        val reminder = EpgReminder(
            id = EpgReminder.idFor("ch1", future),
            channelId = "ch1",
            channelName = "One",
            programTitle = "Film",
            startMs = future,
        )
        val added = AppSettings().withReminder(reminder)
        assertTrue(added.hasReminder("ch1", future))
        assertEquals(1, added.reminders.size)

        val removed = added.withReminder(reminder)
        assertFalse(removed.hasReminder("ch1", future))
        assertTrue(removed.reminders.isEmpty())

        val past = reminder.copy(id = "old", startMs = System.currentTimeMillis() - 600_000L)
        val ignored = added.withReminder(past)
        assertEquals(1, ignored.reminders.size)
        assertFalse(ignored.hasReminder("ch1", past.startMs))
    }

    @Test
    fun aspectCyclesThroughAllModes() {
        var aspect = VideoAspect.FIT
        aspect = aspect.next()
        assertEquals(VideoAspect.FILL, aspect)
        aspect = aspect.next()
        assertEquals(VideoAspect.ZOOM, aspect)
        aspect = aspect.next()
        assertEquals(VideoAspect.RATIO_16_9, aspect)
        aspect = aspect.next()
        assertEquals(VideoAspect.RATIO_4_3, aspect)
        aspect = aspect.next()
        assertEquals(VideoAspect.FIT, aspect)
        assertEquals(VideoAspect.ZOOM, VideoAspect.fromKey("zoom"))
        assertEquals(VideoAspect.FIT, VideoAspect.fromKey("bogus"))
    }
}
