package com.jarvis.iptv.data.epg

import java.io.StringReader
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XmltvParserTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun options(now: Long, maxPerChannel: Int = 8) = XmltvParser.Options(
        nowMs = now,
        windowMs = 6L * 60 * 60 * 1000,
        maxPerChannel = maxPerChannel,
        timeZone = utc,
    )

    @Test
    fun parsesWantedChannelAndFiltersUnwantedPastAndFarFuture() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 0)
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <programme start="20261220173000 +0000" stop="20261220190000 +0000" channel="pro.ro">
                <title lang="ro">Știri</title>
                <desc lang="ro">Descriere emisiune</desc>
              </programme>
              <programme start="20261220180000 +0000" stop="20261220190000 +0000" channel="other.ro">
                <title>Other</title>
              </programme>
              <programme start="20261220160000 +0000" stop="20261220175900 +0000" channel="pro.ro">
                <title>Past</title>
              </programme>
              <programme start="20261221010000 +0000" stop="20261221020000 +0000" channel="pro.ro">
                <title>Far future</title>
              </programme>
            </tv>
        """.trimIndent()

        val result = XmltvParser.parse(
            reader = StringReader(xml),
            wantedTvgIds = setOf("PRO.RO"),
            options = options(now),
        )

        val programs = result["pro.ro"].orEmpty()
        assertEquals(1, programs.size)
        val program = programs.single()
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 17, 30), program.startMs)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 19, 0), program.endMs)
        assertEquals("Știri", program.title)
        assertEquals("Descriere emisiune", program.description)
    }

    @Test
    fun capsProgramsPerChannel() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 6600 - 6600)
        val xml = """
            <tv>
              <programme start="20261220180000 +0000" stop="20261220190000 +0000" channel="a">
                <title>One</title>
              </programme>
              <programme start="20261220190000 +0000" stop="20261220200000 +0000" channel="a">
                <title>Two</title>
              </programme>
              <programme start="20261220200000 +0000" stop="20261220210000 +0000" channel="a">
                <title>Three</title>
              </programme>
            </tv>
        """.trimIndent()

        val result = XmltvParser.parse(StringReader(xml), setOf("a"), options(now, maxPerChannel = 2))

        assertEquals(listOf("One", "Two"), result["a"].orEmpty().map { it.title })
    }

    @Test
    fun parsesTimestampWithOffsetAndWithoutOffset() {
        val withOffset = XmltvParser.parseTimestamp("20261220180000 +0200", utc)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 16, 0), withOffset)
        assertEquals(
            utcMillis(2026, Calendar.DECEMBER, 20, 18, 0),
            XmltvParser.parseTimestamp("20261220180000", utc),
        )
        assertEquals(
            utcMillis(2026, Calendar.DECEMBER, 20, 18, 0),
            XmltvParser.parseTimestamp("202612201800 -0000", utc),
        )
        assertNull(XmltvParser.parseTimestamp("not-a-date", utc))
        assertNull(XmltvParser.parseTimestamp(null, utc))
    }

    @Test
    fun noWantedIdsProducesEmptyMap() {
        val xml = """<tv><programme start="20261220180000 +0000" stop="20261220190000 +0000" channel="a"><title>One</title></programme></tv>"""
        val result = XmltvParser.parse(StringReader(xml), emptySet(), options(utcMillis(2026, Calendar.DECEMBER, 20, 18, 0)))
        assertTrue(result.isEmpty())
    }

    @Test
    fun matchesChannelsByDisplayNameAcrossMultiDayWindow() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 0)
        val xml = """
            <tv>
              <channel id="pro.ro"><display-name>Pro TV HD</display-name></channel>
              <programme start="20261222180000 +0000" stop="20261222190000 +0000" channel="pro.ro">
                <title>Movie</title>
              </programme>
            </tv>
        """.trimIndent()
        val result = XmltvParser.parse(
            reader = StringReader(xml),
            wantedTvgIds = emptySet(),
            options = XmltvParser.Options(
                nowMs = now,
                timeZone = utc,
                wantedChannelNames = setOf("Pro TV"),
            ),
        )

        assertEquals(72L * 60L * 60L * 1000L, XmltvParser.DEFAULT_WINDOW_MS)
        val key = EpgSourceUrls.nameLookupKey(EpgSourceUrls.normalizeChannelName("Pro TV"))
        assertEquals(listOf("Movie"), result[key].orEmpty().map { it.title })
    }

    @Test
    fun normalizeChannelNameStripsDiacriticsAndQualitySuffixes() {
        assertEquals("pro tv", EpgSourceUrls.normalizeChannelName(" Pro  TV HD "))
        assertEquals("antena 1", EpgSourceUrls.normalizeChannelName("Antena 1 FHD"))
        assertEquals("stiri", EpgSourceUrls.normalizeChannelName("Știri"))
    }
}
