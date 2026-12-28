package com.jarvis.iptv.data.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleCuesTest {
    @Test
    fun parsesStandardSrtWithMultilineCues() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Bună ziua!
            Ce faci?

            2
            00:00:04,000 --> 00:00:06,250
            <i>Bine</i>, mulțumesc.

        """.trimIndent()

        val cues = SubtitleCues.parse(srt)

        assertEquals(2, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("Bună ziua!\nCe faci?", cues[0].text)
        assertEquals(4_000L, cues[1].startMs)
        assertEquals(6_250L, cues[1].endMs)
        assertEquals("Bine, mulțumesc.", cues[1].text)
    }

    @Test
    fun handlesBomCrlfDotMillisecondsAndOverrideTags() {
        val srt = "\uFEFF1\r\n00:00:00.500 --> 00:00:02.000\r\n{\\an8}<font color=\"#fff\">Salut</font>\r\n\r\n" +
            "2\r\n00:00:02.100 --> 00:00:04.000\r\n<u>Linia 1</u>\r\n<font color=\"#fff\">Linia 2</font>"

        val cues = SubtitleCues.parse(srt)

        assertEquals(2, cues.size)
        assertEquals(500L, cues[0].startMs)
        assertEquals(2_000L, cues[0].endMs)
        assertEquals("Salut", cues[0].text)
        assertEquals(2_100L, cues[1].startMs)
        assertEquals("Linia 1\nLinia 2", cues[1].text)
    }

    @Test
    fun skipsInvalidBlocksAndSortsByStartTime() {
        val srt = """
            garbage block without timing

            2
            00:00:10,000 --> 00:00:12,000
            Later

            3
            00:00:05,000 --> 00:00:05,000
            Zero duration

            1
            00:00:01,000 --> 00:00:02,000
            Earlier

            4
            not a timestamp
            Text
        """.trimIndent()

        val cues = SubtitleCues.parse(srt)

        assertEquals(listOf("Earlier", "Later"), cues.map { it.text })
        assertEquals(listOf(1_000L, 10_000L), cues.map { it.startMs })
    }

    @Test
    fun parsesHoursOver99MinutesAndShortMillis() {
        val srt = "1\n01:02:03,4 --> 01:02:05,50\nText\n"
        val cues = SubtitleCues.parse(srt)
        assertEquals(1, cues.size)
        assertEquals(3_723_400L, cues[0].startMs)
        assertEquals(3_725_500L, cues[0].endMs)
    }

    @Test
    fun parseReturnsEmptyForBlankOrGarbageInput() {
        assertTrue(SubtitleCues.parse("").isEmpty())
        assertTrue(SubtitleCues.parse("no subtitles here").isEmpty())
        assertTrue(SubtitleCues.parse("1\n00:00:01,000 --> 00:00:02,000\n\n").isEmpty())
    }

    @Test
    fun textAtUsesInclusiveStartAndExclusiveEnd() {
        val cues = listOf(
            SubtitleCue(1_000L, 2_000L, "One"),
            SubtitleCue(3_000L, 4_000L, "Two"),
        )
        assertNull(SubtitleCues.textAt(cues, 999L))
        assertEquals("One", SubtitleCues.textAt(cues, 1_000L))
        assertEquals("One", SubtitleCues.textAt(cues, 1_999L))
        assertNull(SubtitleCues.textAt(cues, 2_000L))
        assertNull(SubtitleCues.textAt(cues, 2_500L))
        assertEquals("Two", SubtitleCues.textAt(cues, 3_000L))
        assertEquals("Two", SubtitleCues.textAt(cues, 3_999L))
        assertNull(SubtitleCues.textAt(cues, 4_000L))
        assertNull(SubtitleCues.textAt(emptyList(), 1_500L))
        assertNull(SubtitleCues.textAt(cues, -1L))
    }

    @Test
    fun textAtCombinesOverlappingCues() {
        val cues = listOf(
            SubtitleCue(1_000L, 5_000L, "Top"),
            SubtitleCue(2_000L, 3_000L, "Bottom"),
        )
        assertEquals("Top\nBottom", SubtitleCues.textAt(cues, 2_500L))
        assertEquals("Top", SubtitleCues.textAt(cues, 4_000L))
    }

    @Test
    fun textAtWithDelayShiftsPositiveDelayLater() {
        val cues = listOf(SubtitleCue(1_000L, 2_000L, "Hi"))
        // Positive delay shows the cue 500 ms later and hides it 500 ms later.
        assertNull(SubtitleCues.textAtWithDelay(cues, 1_200L, delayMs = 500L))
        assertEquals("Hi", SubtitleCues.textAtWithDelay(cues, 1_500L, delayMs = 500L))
        assertEquals("Hi", SubtitleCues.textAtWithDelay(cues, 2_400L, delayMs = 500L))
        assertNull(SubtitleCues.textAtWithDelay(cues, 2_500L, delayMs = 500L))
        // Negative delay shows it earlier.
        assertEquals("Hi", SubtitleCues.textAtWithDelay(cues, 700L, delayMs = -500L))
        assertNull(SubtitleCues.textAtWithDelay(cues, 1_600L, delayMs = -500L))
    }
}
