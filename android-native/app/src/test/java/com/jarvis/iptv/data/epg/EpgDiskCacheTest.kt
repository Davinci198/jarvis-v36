package com.jarvis.iptv.data.epg

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpgDiskCacheTest {
    private fun tempFile(name: String): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "jarvis-epg-test-${System.nanoTime()}")
        dir.mkdirs()
        return File(dir, name)
    }

    @Test
    fun savesCompressedCacheAndLoadsItBack() {
        val file = tempFile("epg-cache.json")
        val cache = EpgDiskCache(file)
        val now = System.currentTimeMillis()
        val programs = listOf(
            EpgProgram(startMs = now, endMs = now + 3_600_000L, title = "News", description = "Desc"),
        )
        cache.save("src-1", mapOf("ch-1" to programs), savedAtMs = now)

        val bytes = file.readBytes()
        assertTrue(
            "cache should be gzip-compressed",
            bytes.size >= 2 &&
                (bytes[0].toInt() and 0xFF) == 0x1f &&
                (bytes[1].toInt() and 0xFF) == 0x8b,
        )

        val loaded = cache.load("src-1")
        assertEquals("src-1", loaded?.sourceId)
        assertEquals(1, loaded?.channelPrograms?.size)
        assertEquals("News", loaded?.channelPrograms?.get("ch-1")?.single()?.title)
        assertTrue(cache.load("other-source") == null)

        file.parentFile?.deleteRecursively()
    }

    @Test
    fun loadsLegacyPlainJsonCache() {
        val file = tempFile("legacy-epg-cache.json")
        val now = System.currentTimeMillis()
        file.writeText(
            """{"sourceId":"src-legacy","savedAtMs":$now,"programs":{"ch-1":[{"startMs":$now,"endMs":${now + 600_000L},"title":"Old plain cache"}]}}""",
        )
        val cache = EpgDiskCache(file)

        val loaded = cache.load("src-legacy")
        assertEquals("Old plain cache", loaded?.channelPrograms?.get("ch-1")?.single()?.title)

        file.parentFile?.deleteRecursively()
    }
}
