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
            id = EpgReminder.idFor(null, "ch1", future),
            channelId = "ch1",
            channelName = "One",
            programTitle = "Film",
            startMs = future,
        )
        val added = AppSettings().withReminder(reminder)
        assertTrue(added.hasReminder(null, "ch1", future))
        assertEquals(1, added.reminders.size)

        val removed = added.withReminder(reminder)
        assertFalse(removed.hasReminder(null, "ch1", future))
        assertTrue(removed.reminders.isEmpty())

        val past = reminder.copy(id = "old", startMs = System.currentTimeMillis() - 600_000L)
        val ignored = added.withReminder(past)
        assertEquals(1, ignored.reminders.size)
        assertFalse(ignored.hasReminder(null, "ch1", past.startMs))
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

    @Test
    fun providerReminderIsolationAndCleanup() {
        val future = System.currentTimeMillis() + 600_000L
        val rA = EpgReminder(
            id = EpgReminder.idFor("A", "ch1", future),
            channelId = "ch1",
            channelName = "One",
            programTitle = "Film",
            startMs = future,
            listId = "A",
        )
        val rB = rA.copy(id = EpgReminder.idFor("B", "ch1", future), listId = "B")
        val added = AppSettings().withReminder(rA).withReminder(rB)
        assertTrue(added.hasReminder("A", "ch1", future))
        assertTrue(added.hasReminder("B", "ch1", future))
        assertEquals(1, added.remindersFor("A").size)
        val cleaned = added.withoutProvider("A", "src-a")
        assertTrue(cleaned.remindersFor("A").isEmpty())
        assertTrue(cleaned.hasReminder("B", "ch1", future))
        assertFalse(cleaned.hasReminder("A", "ch1", future))
    }

    @Test
    fun legacySettingsMigrateIdempotentlyToCurrentProvider() {
        val future = 5000L
        val legacy = AppSettings(
            liveGroup = "News", moviesGroup = "Films", seriesGroup = "Shows",
            lastPlaylistRefreshAtMs = 111L, lastEpgRefreshAtMs = 222L,
            reminders = listOf(EpgReminder("ch1|5000", "ch1", "One", "Film", 5000L)),
        )
        val migrated = legacy.migrateForProvider("A", "src-a")
        assertEquals(GroupSelection("News", "Films", "Shows"), migrated.groupSelections["A"])
        assertEquals(111L, migrated.lastPlaylistRefreshFor("A"))
        assertEquals(222L, migrated.lastEpgRefreshFor("src-a"))
        val reminder = migrated.reminders.single()
        assertEquals("A", reminder.listId)
        assertEquals(EpgReminder.idFor("A", "ch1", 5000L), reminder.id)
        assertEquals(migrated, migrated.migrateForProvider("A", "src-a"))
        assertEquals(GroupSelection(), migrated.migrateForProvider("B", "src-b").groupSelectionFor("B"))
    }

    @Test
    fun fallbackAndRetention() {
        val legacy = AppSettings(liveGroup = "News", lastPlaylistRefreshAtMs = 50L, lastEpgRefreshAtMs = 70L)
        assertEquals(GroupSelection("News"), legacy.groupSelectionFor("A"))
        assertEquals(50L, legacy.lastPlaylistRefreshFor("A"))
        assertEquals(70L, legacy.lastEpgRefreshFor("src"))
        val withA = legacy.migrateForProvider("A", "src")
        assertEquals(GroupSelection(), withA.groupSelectionFor("B"))
        assertEquals(0L, withA.lastPlaylistRefreshFor("B"))
        assertEquals(0L, withA.lastEpgRefreshFor("src-b"))

        val future = System.currentTimeMillis() + 600_000L
        val rA = EpgReminder(id = EpgReminder.idFor("A", "ch1", future), channelId = "ch1", channelName = "One", programTitle = "Film", startMs = future, listId = "A")
        val rB = rA.copy(id = EpgReminder.idFor("B", "ch1", future), listId = "B")
        val settings = AppSettings(
            groupSelections = mapOf("A" to GroupSelection("News"), "B" to GroupSelection("Other")),
            lastPlaylistRefreshByList = mapOf("A" to 50L, "B" to 60L),
            lastEpgRefreshBySource = mapOf("src-a" to 70L, "src-b" to 80L),
            reminders = listOf(rA, rB),
        )
        val retained = settings.retainProviders(setOf("A"), setOf("src-a"))
        assertEquals(mapOf("A" to GroupSelection("News")), retained.groupSelections)
        assertEquals(mapOf("A" to 50L), retained.lastPlaylistRefreshByList)
        assertEquals(mapOf("src-a" to 70L), retained.lastEpgRefreshBySource)
        assertEquals(1, retained.reminders.size)
    }

    @Test
    fun migrateForProviderPrefersScopedReminderOnCollision() {
        val future = 5000L
        val scoped = EpgReminder(
            id = EpgReminder.idFor("A", "ch1", future),
            channelId = "ch1",
            channelName = "Scoped",
            programTitle = "Film",
            startMs = future,
            listId = "A",
        )
        val legacy = EpgReminder(
            id = EpgReminder.idFor(null, "ch1", future), // will rewrite to same id as scoped
            channelId = "ch1",
            channelName = "Legacy",
            programTitle = "Film",
            startMs = future,
            listId = null,
        )
        val unrelated = EpgReminder(
            id = EpgReminder.idFor(null, "ch2", future),
            channelId = "ch2",
            channelName = "Other",
            programTitle = "Show",
            startMs = future,
            listId = null,
        )
        val settings = AppSettings(reminders = listOf(scoped, legacy, unrelated))
        val migrated = settings.migrateForProvider("A", "src-a")

        // one reminder for the colliding channel/start, and it is the scoped one
        val colliding = migrated.reminders.filter { it.channelId == "ch1" && it.startMs == future }
        assertEquals(1, colliding.size)
        assertEquals("Scoped", colliding.single().channelName)
        // unrelated legacy reminder migrated too
        assertTrue(migrated.reminders.any { it.channelId == "ch2" && it.listId == "A" })
        assertEquals(2, migrated.reminders.size)
    }

    @Test
    fun subtitleAndDolbyDefaultsAreEnabled() {
        val defaults = AppSettings()
        assertTrue(defaults.subtitlesEnabled)
        assertEquals("ro", defaults.subtitleLanguage)
        assertTrue(defaults.preferDolbyAudio)
        assertEquals(0, defaults.subtitleScalePercent)
        val updated = defaults.copy(
            subtitlesEnabled = false,
            preferDolbyAudio = false,
            subtitleScalePercent = 115,
        )
        assertFalse(updated.subtitlesEnabled)
        assertFalse(updated.preferDolbyAudio)
        assertEquals("ro", updated.subtitleLanguage)
        assertEquals(115, updated.subtitleScalePercent)
    }

    @Test
    fun epgChannelMappingRoundTripsAndIsPrunedWithProviders() {
        val settings = AppSettings()
            .withEpgOverride("src-a", "ch1", " pro.ro ")
            .withEpgOverride("src-b", "ch2", "other.ro")
        assertEquals("pro.ro", settings.epgOverrideFor("src-a", "ch1"))
        assertEquals("other.ro", settings.epgOverrideFor("src-b", "ch2"))

        val cleared = settings.withEpgOverride("src-a", "ch1", "  ")
        assertEquals(null, cleared.epgOverrideFor("src-a", "ch1"))
        assertEquals("other.ro", cleared.epgOverrideFor("src-b", "ch2"))

        val withoutA = settings.withoutProvider("list-a", "src-a")
        assertEquals(null, withoutA.epgOverrideFor("src-a", "ch1"))
        assertEquals("other.ro", withoutA.epgOverrideFor("src-b", "ch2"))

        val retained = settings.retainProviders(setOf("list-a"), setOf("src-a"))
        assertEquals("pro.ro", retained.epgOverrideFor("src-a", "ch1"))
        assertEquals(null, retained.epgOverrideFor("src-b", "ch2"))
    }

    @Test
    fun secondaryCacheSlotsArePrunedWithProviders() {
        val settings = AppSettings(
            secondaryCacheSelectionManual = true,
            secondaryCacheSlot1Id = "list-a",
            secondaryCacheSlot2Id = "list-b",
        )
        val withoutA = settings.withoutProvider("list-a", "src-a")
        assertEquals("", withoutA.secondaryCacheSlot1Id)
        assertEquals("list-b", withoutA.secondaryCacheSlot2Id)
        assertTrue(withoutA.secondaryCacheSelectionManual)

        val retained = settings.retainProviders(setOf("list-a"), setOf("src-a"))
        assertEquals("list-a", retained.secondaryCacheSlot1Id)
        assertEquals("", retained.secondaryCacheSlot2Id)
    }
}
