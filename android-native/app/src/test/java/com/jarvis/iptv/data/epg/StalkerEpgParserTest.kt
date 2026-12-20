package com.jarvis.iptv.data.epg

import java.util.Calendar
import java.util.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StalkerEpgParserTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun event(
        name: String? = null,
        descr: String? = null,
        time: String? = null,
        timeTo: String? = null,
        duration: Int? = null,
    ): JsonObject = buildJsonObject {
        if (name != null) put("name", name)
        if (descr != null) put("descr", descr)
        if (time != null) put("time", time)
        if (timeTo != null) put("time_to", timeTo)
        if (duration != null) put("duration", duration)
    }

    @Test
    fun parsesEventsSortsAndFiltersEnded() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 30)
        val payload = buildJsonObject {
            put(
                "data",
                JsonArray(
                    listOf(
                        event(
                            name = "Next",
                            time = "2026-12-20 19:00:00",
                            timeTo = "2026-12-20 20:00:00",
                        ),
                        event(
                            name = "Now",
                            descr = "Descriere",
                            time = "2026-12-20 18:00:00",
                            timeTo = "2026-12-20 19:00:00",
                        ),
                        event(
                            name = "Old",
                            time = "2026-12-20 16:00:00",
                            timeTo = "2026-12-20 17:00:00",
                        ),
                    ),
                ),
            )
        }

        val programs = StalkerEpgParser.parse(payload, now, utc)

        assertEquals(listOf("Now", "Next"), programs.map { it.title })
        assertEquals("Descriere", programs.first().description)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 18, 0), programs.first().startMs)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 19, 0), programs.first().endMs)
    }

    @Test
    fun derivesEndFromNextStartOrDuration() {
        val now = utcMillis(2026, Calendar.DECEMBER, 20, 18, 0)
        val payload = buildJsonObject {
            put(
                "data",
                JsonArray(
                    listOf(
                        event(name = "First", time = "2026-12-20 18:00:00"),
                        event(name = "Second", time = "2026-12-20 19:00:00", duration = 1800),
                    ),
                ),
            )
        }

        val programs = StalkerEpgParser.parse(payload, now, utc)

        assertEquals(2, programs.size)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 19, 0), programs[0].endMs)
        assertEquals(utcMillis(2026, Calendar.DECEMBER, 20, 19, 30), programs[1].endMs)
    }

    @Test
    fun acceptsDirectArrayAndEpochTimes() {
        val now = 1_700_000_000_000L
        val payload = JsonArray(
            listOf(
                buildJsonObject {
                    put("title", "Epoch")
                    put("start", "1700000000")
                    put("end", "1700003600")
                },
            ),
        )

        val programs = StalkerEpgParser.parse(payload, now, utc)

        assertEquals(1, programs.size)
        assertEquals("Epoch", programs.single().title)
        assertEquals(1_700_000_000_000L, programs.single().startMs)
        assertEquals(1_700_003_600_000L, programs.single().endMs)
    }

    @Test
    fun invalidPayloadReturnsEmpty() {
        assertTrue(StalkerEpgParser.parse(null, 1L, utc).isEmpty())
        assertTrue(StalkerEpgParser.parse(JsonPrimitive("nope"), 1L, utc).isEmpty())
    }
}
