package com.jarvis.iptv.data.subtitles

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SubtitleCacheTest {
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("jarvis-subtitle-cache").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun cacheKeyIsDeterministicAndScoped() {
        val a = SubtitleCache.cacheKey("list-a", "Film Test", 2020, null, null, "ro", "file-1")
        val again = SubtitleCache.cacheKey("list-a", "  film   test ", 2020, null, null, "RO", "file-1")
        val otherList = SubtitleCache.cacheKey("list-b", "Film Test", 2020, null, null, "ro", "file-1")
        val otherFile = SubtitleCache.cacheKey("list-a", "Film Test", 2020, null, null, "ro", "file-2")
        val otherSeason = SubtitleCache.cacheKey("list-a", "Film Test", 2020, 1, 2, "ro", "file-1")
        assertEquals(a, again)
        assertNotEquals(a, otherList)
        assertNotEquals(a, otherFile)
        assertNotEquals(a, otherSeason)
        assertEquals(64, a.length)
    }

    @Test
    fun writeReadAndClear() {
        val cache = SubtitleCache(dir)
        val key = "abc123"
        assertNull(cache.read(key))
        assertTrue(cache.cacheKey("l", "T", 2000, null, null, "ro", "1").matches(Regex("[0-9a-f]{64}")))
        val file = cache.write(key, "1\n00:00:01,000 --> 00:00:02,000\nSalut\n")
        assertEquals("1\n00:00:01,000 --> 00:00:02,000\nSalut\n", file.readText(Charsets.UTF_8))
        assertNotNull(cache.read(key))
        assertEquals(1, cache.list().size)
        cache.clear()
        assertNull(cache.read(key))
    }

    @Test
    fun pruneKeepsNewestFilesWithinLimits() {
        val writer = SubtitleCache(dir, maxFiles = 10, maxBytes = 1024)
        val oldest = writer.write("oldest", "1\nold\n")
        val middle = writer.write("middle", "1\nmid\n")
        val newest = writer.write("newest", "1\nnew\n")
        oldest.setLastModified(1_000L)
        middle.setLastModified(2_000L)
        newest.setLastModified(3_000L)
        val cache = SubtitleCache(dir, maxFiles = 2, maxBytes = 1024)
        cache.prune()
        val remaining = cache.list().map { it.name }.toSet()
        assertEquals(setOf("middle.srt", "newest.srt"), remaining)
    }

    @Test
    fun pruneBySizeDropsOldest() {
        val writer = SubtitleCache(dir, maxFiles = 100, maxBytes = 1_000)
        val first = writer.write("one", "1234567890")
        val second = writer.write("two", "1234567890")
        first.setLastModified(1_000L)
        second.setLastModified(2_000L)
        val cache = SubtitleCache(dir, maxFiles = 100, maxBytes = 15)
        cache.prune()
        assertEquals(listOf("two.srt"), cache.list().map { it.name })
        assertTrue(cache.list().sumOf { it.length() } <= 15)
    }
}
