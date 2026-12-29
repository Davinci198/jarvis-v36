package com.jarvis.iptv.data.epg

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.SourceConfig
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EpgControllerTest {
    private class FakeRemote : EpgRemote {
        var playlistUrls: List<String> = emptyList()
        var xmltvByTvg: Map<String, List<EpgProgram>> = emptyMap()
        var xmltvByNameKey: Map<String, List<EpgProgram>> = emptyMap()
        var stalkerByChannel: Map<String, List<EpgProgram>> = emptyMap()

        var playlistCalls = 0
        var xmltvCalls = 0
        var stalkerCalls = 0
        var stalkerBulkCalls = 0
        var stalkerBulkByChannel: Map<String, List<EpgProgram>>? = null
        var stalkerBulkError: Exception? = null
        var lastPlaylistUrl: String? = null
        var lastXmltvUrl: String? = null
        val lastWanted = mutableSetOf<String>()

        override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> {
            playlistCalls += 1
            lastPlaylistUrl = playlistUrl
            return playlistUrls
        }

        override suspend fun fetchXmltv(
            url: String,
            headers: Map<String, String>,
            wantedTvgIds: Set<String>,
            nowMs: Long,
            windowMs: Long,
            maxPerChannel: Int,
            wantedChannelNames: Set<String>,
        ): Map<String, List<EpgProgram>> {
            xmltvCalls += 1
            lastXmltvUrl = url
            lastWanted += wantedTvgIds
            val byId = wantedTvgIds.mapNotNull { id ->
                xmltvByTvg[id]?.let { id to it }
            }
            val byName = wantedChannelNames.mapNotNull { key ->
                xmltvByNameKey[key]?.let { EpgSourceUrls.nameLookupKey(key) to it }
            }
            return (byId + byName).toMap()
        }

        override suspend fun fetchStalkerShortEpg(
            portal: String,
            mac: String,
            channelId: String,
            nowMs: Long,
        ): List<EpgProgram> {
            stalkerCalls += 1
            return stalkerByChannel[channelId].orEmpty()
        }

        override suspend fun fetchStalkerBulkEpg(
            portal: String,
            mac: String,
            nowMs: Long,
            periodHours: Int,
        ): Map<String, List<EpgProgram>>? {
            stalkerBulkCalls += 1
            stalkerBulkError?.let { throw it }
            return stalkerBulkByChannel
        }
    }

    private fun channel(
        id: String,
        kind: ChannelKind = ChannelKind.LIVE,
        tvgId: String? = null,
        stalker: Boolean = false,
    ) = Channel(
        id = id,
        name = "Channel $id",
        url = if (stalker) "" else "https://example.test/$id.m3u8",
        tvgId = tvgId,
        kind = kind,
        stalker = stalker,
        cmd = if (stalker) "ffmpeg http://example.test/$id" else null,
    )

    private fun program(title: String, start: Long = 1000L, end: Long = 4600L) =
        EpgProgram(startMs = start, endMs = end, title = title, description = "desc")

    @Test
    fun m3uBulkLoadsXmltvAndMapsProgramsToChannelIds() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://epg.test/guide.xml")
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "Pro.RO")
        val noEpg = channel("live-2")
        val source = SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1")

        controller.prepare(source, listOf(live, noEpg))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals("src-1", controller.state.value.sourceId)
        assertEquals(listOf("Știri"), controller.state.value.programsFor(live).map { it.title })
        assertTrue(controller.state.value.programsFor(noEpg).isEmpty())
        assertEquals(setOf("pro.ro"), remote.lastWanted)
        assertEquals("http://list.test/list.m3u", remote.lastPlaylistUrl)

        controller.request(null)
        advanceUntilIdle()
        assertEquals(1, remote.playlistCalls)
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun xtreamBulkUsesXmltvEndpoint() = runTest {
        val remote = FakeRemote().apply {
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Film")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.Xtream("example.test", "u", "p", "src-x")

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(0, remote.playlistCalls)
        assertEquals("http://example.test/xmltv.php?username=u&password=p", remote.lastXmltvUrl)
        assertEquals("Film", controller.state.value.programsFor(live).single().title)
    }

    @Test
    fun stalkerLoadsPerChannelOnDemandAndCaches() = runTest {
        val remote = FakeRemote().apply {
            stalkerByChannel = mapOf(
                "stalker-live-42" to listOf(program("Știri", start = 9_000L, end = 12_000L)),
            )
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val first = channel("stalker-live-42", stalker = true)
        val second = channel("stalker-live-43", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(first, second))
        controller.request(first)
        advanceUntilIdle()

        assertEquals(EpgStatus.IDLE, controller.state.value.status)
        assertEquals("Știri", controller.state.value.programsFor(first).single().title)
        assertFalse(controller.state.value.isLoadingFor(first))
        assertEquals(1, remote.stalkerCalls)

        controller.request(first)
        advanceUntilIdle()
        assertEquals(1, remote.stalkerCalls)
        assertTrue(controller.state.value.programsFor(second).isEmpty())
    }

    @Test
    fun stalkerCacheEvictsOldestChannels() = runTest {
        val remote = FakeRemote().apply {
            stalkerByChannel = (1..3).associate { id ->
                "stalker-live-$id" to listOf(program("P$id"))
            }
        }
        val controller = EpgController(
            remote = remote,
            scope = this,
            clock = { 10_000L },
            maxStalkerChannels = 1,
        )
        val c1 = channel("stalker-live-1", stalker = true)
        val c2 = channel("stalker-live-2", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(c1, c2))
        controller.request(c1)
        advanceUntilIdle()
        controller.request(c2)
        advanceUntilIdle()

        assertEquals(listOf("P2"), controller.state.value.programsFor(c2).map { it.title })
        assertTrue(controller.state.value.programsFor(c1).isEmpty())
    }

    @Test
    fun prepareSameSourceAndChannelsKeepsStateAndCache() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://epg.test/guide.xml")
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1")
        val channels = listOf(live)

        controller.prepare(source, channels)
        controller.request(null)
        advanceUntilIdle()
        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals(1, controller.state.value.programsFor(live).size)

        controller.prepare(source, channels)
        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals(1, controller.state.value.programsFor(live).size)

        controller.request(null)
        advanceUntilIdle()
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun prepareNewSourceClearsPreviousState() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://epg.test/guide.xml")
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        controller.prepare(SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1"), listOf(live))
        controller.request(null)
        advanceUntilIdle()
        assertEquals(EpgStatus.READY, controller.state.value.status)

        val newChannel = channel("live-9", tvgId = "other.ro")
        controller.prepare(SourceConfig.Xtream("example.test", "u", "p", "src-2"), listOf(newChannel))

        assertEquals("src-2", controller.state.value.sourceId)
        assertEquals(EpgStatus.IDLE, controller.state.value.status)
        assertTrue(controller.state.value.channelPrograms.isEmpty())
    }

    @Test
    fun stalkerFailureClearsAttemptedAndRetries() = runTest {
        var calls = 0
        val remote = object : EpgRemote {
            override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> = emptyList()
            override suspend fun fetchXmltv(
                url: String,
                headers: Map<String, String>,
                wantedTvgIds: Set<String>,
                nowMs: Long,
                windowMs: Long,
                maxPerChannel: Int,
                wantedChannelNames: Set<String>,
            ): Map<String, List<EpgProgram>> = emptyMap()
            override suspend fun fetchStalkerShortEpg(
                portal: String,
                mac: String,
                channelId: String,
                nowMs: Long,
            ): List<EpgProgram> {
                calls += 1
                if (calls == 1) error("boom")
                return listOf(EpgProgram(startMs = 1000L, endMs = 4600L, title = "Recovered", description = "d"))
            }
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("stalker-live-42", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(live))
        controller.request(live)
        advanceUntilIdle()
        assertTrue(controller.state.value.programsFor(live).isEmpty())
        assertEquals(1, calls)

        controller.request(live)
        advanceUntilIdle()
        assertEquals("Recovered", controller.state.value.programsFor(live).single().title)
        assertEquals(2, calls)
    }

    @Test
    fun xmltvBulkMergesPartialSourcesInsteadOfStoppingAtFirstNonEmpty() = runTest {
        val remote = object : EpgRemote {
            override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> =
                listOf("http://epg.test/one.xml", "http://epg.test/two.xml")

            override suspend fun fetchXmltv(
                url: String,
                headers: Map<String, String>,
                wantedTvgIds: Set<String>,
                nowMs: Long,
                windowMs: Long,
                maxPerChannel: Int,
                wantedChannelNames: Set<String>,
            ): Map<String, List<EpgProgram>> = when (url) {
                "http://epg.test/one.xml" -> mapOf("a.ro" to listOf(program("A")))
                "http://epg.test/two.xml" -> mapOf("b.ro" to listOf(program("B")))
                else -> emptyMap()
            }

            override suspend fun fetchStalkerShortEpg(
                portal: String,
                mac: String,
                channelId: String,
                nowMs: Long,
            ): List<EpgProgram> = emptyList()
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val a = channel("live-a", tvgId = "a.ro")
        val b = channel("live-b", tvgId = "b.ro")
        controller.prepare(SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1"), listOf(a, b))

        controller.request(null)
        advanceUntilIdle()

        assertEquals(listOf("A"), controller.state.value.programsFor(a).map { it.title })
        assertEquals(listOf("B"), controller.state.value.programsFor(b).map { it.title })
    }

    @Test
    fun stalkerRequestSkipsDuplicateWhileFreshOrInFlight() = runTest {
        var calls = 0
        val remote = object : EpgRemote {
            override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> = emptyList()
            override suspend fun fetchXmltv(
                url: String,
                headers: Map<String, String>,
                wantedTvgIds: Set<String>,
                nowMs: Long,
                windowMs: Long,
                maxPerChannel: Int,
                wantedChannelNames: Set<String>,
            ): Map<String, List<EpgProgram>> = emptyMap()
            override suspend fun fetchStalkerShortEpg(
                portal: String,
                mac: String,
                channelId: String,
                nowMs: Long,
            ): List<EpgProgram> {
                calls += 1
                return listOf(program("P$calls", start = 9_000L, end = 12_000L))
            }
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val first = channel("stalker-live-1", stalker = true)
        val second = channel("stalker-live-2", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")
        controller.prepare(source, listOf(first, second))

        controller.request(first)
        controller.request(first) // duplicate while in-flight/same focus window
        advanceUntilIdle()
        assertEquals(1, calls)

        controller.request(first) // already has fresh programs
        advanceUntilIdle()
        assertEquals(1, calls)

        controller.request(second)
        advanceUntilIdle()
        assertEquals(2, calls)
    }

    @Test
    fun stalkerBulkEpgPopulatesAllChannelsAndAvoidsRepeatedLoads() = runTest {
        val remote = FakeRemote().apply {
            stalkerBulkByChannel = mapOf(
                "42" to listOf(program("Bulk News", start = 9_000L, end = 12_000L)),
                "43" to listOf(program("Bulk Movie", start = 9_000L, end = 12_000L)),
            )
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val first = channel("stalker-live-42", stalker = true)
        val second = channel("stalker-live-43", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(first, second))
        controller.request(first)
        advanceUntilIdle()

        assertEquals(1, remote.stalkerBulkCalls)
        assertEquals("Bulk News", controller.state.value.programsFor(first).single().title)
        assertEquals("Bulk Movie", controller.state.value.programsFor(second).single().title)
        val shortCallsAfterFirst = remote.stalkerCalls

        controller.request(second)
        advanceUntilIdle()
        assertEquals(1, remote.stalkerBulkCalls)
        assertEquals(shortCallsAfterFirst, remote.stalkerCalls)
    }

    @Test
    fun stalkerNullRequestStartsBulkEpg() = runTest {
        val remote = FakeRemote().apply {
            stalkerBulkByChannel = mapOf(
                "42" to listOf(program("Bulk News", start = 9_000L, end = 12_000L)),
            )
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("stalker-live-42", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(1, remote.stalkerBulkCalls)
        assertEquals("Bulk News", controller.state.value.programsFor(live).single().title)
        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals(0, remote.stalkerCalls)
    }

    @Test
    fun stalkerRefreshFetchesBulkAndReplacesDiskCache() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir"), "jarvis-epg-refresh-${System.nanoTime()}")
        dir.mkdirs()
        val file = File(dir, "epg-cache.json")
        val wallNow = System.currentTimeMillis()
        val cache = EpgDiskCache(file)
        val live = channel("stalker-live-42", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-refresh")
        cache.save(
            source.sourceId,
            mapOf(
                live.id to listOf(
                    program("Old Show", start = wallNow - 1_000L, end = wallNow + 600_000L),
                ),
            ),
            savedAtMs = wallNow,
        )
        val remote = FakeRemote().apply {
            stalkerBulkByChannel = mapOf(
                "42" to listOf(
                    program("Fresh Show", start = wallNow - 1_000L, end = wallNow + 600_000L),
                ),
            )
        }
        val controller = EpgController(remote = remote, scope = this, cache = cache)

        controller.prepare(source, listOf(live))
        advanceUntilIdle()
        assertEquals("Old Show", controller.state.value.programsFor(live).single().title)

        val job = controller.refresh()
        assertNotNull(job)
        advanceUntilIdle()

        assertEquals(1, remote.stalkerBulkCalls)
        assertEquals("Fresh Show", controller.state.value.programsFor(live).single().title)
        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals("Fresh Show", cache.load(source.sourceId)?.programsFor(live)?.single()?.title)
        file.parentFile?.deleteRecursively()
    }

    @Test
    fun stalkerRetriesAfterProgramsExpire() = runTest {
        var now = 10_000L
        var calls = 0
        val remote = object : EpgRemote {
            override suspend fun fetchPlaylistEpgUrls(playlistUrl: String, mac: String?): List<String> = emptyList()
            override suspend fun fetchXmltv(
                url: String,
                headers: Map<String, String>,
                wantedTvgIds: Set<String>,
                nowMs: Long,
                windowMs: Long,
                maxPerChannel: Int,
                wantedChannelNames: Set<String>,
            ): Map<String, List<EpgProgram>> = emptyMap()

            override suspend fun fetchStalkerShortEpg(
                portal: String,
                mac: String,
                channelId: String,
                nowMs: Long,
            ): List<EpgProgram> {
                calls += 1
                return listOf(
                    EpgProgram(
                        startMs = 9_000L,
                        endMs = if (calls == 1) 12_000L else 18_000L,
                        title = "Run$calls",
                    ),
                )
            }
        }
        val controller = EpgController(remote = remote, scope = this, clock = { now })
        val live = channel("stalker-live-42", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(live))
        controller.request(live)
        advanceUntilIdle()
        assertEquals("Run1", controller.state.value.programsFor(live).single().title)

        now = 13_000L
        controller.request(live)
        advanceUntilIdle()
        assertEquals("Run2", controller.state.value.programsFor(live).single().title)
        assertEquals(2, calls)
    }

    @Test
    fun stalkerBulkFailureFallsBackToPerChannelEpg() = runTest {
        val remote = FakeRemote().apply {
            stalkerBulkError = java.io.IOException("bulk failed")
            stalkerByChannel = mapOf(
                "stalker-live-42" to listOf(program("Short News", start = 9_000L, end = 12_000L)),
                "stalker-live-43" to listOf(program("Short Movie", start = 9_000L, end = 12_000L)),
            )
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val first = channel("stalker-live-42", stalker = true)
        val second = channel("stalker-live-43", stalker = true)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-s")

        controller.prepare(source, listOf(first, second))
        controller.request(first)
        advanceUntilIdle()
        assertEquals("Short News", controller.state.value.programsFor(first).single().title)

        controller.request(second)
        advanceUntilIdle()
        assertEquals("Short Movie", controller.state.value.programsFor(second).single().title)
        assertEquals(1, remote.stalkerBulkCalls)
    }

    @Test
    fun m3uUrlManualEpgUrlTakesPriorityOverHeader() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://header.test/guide.xml")
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.M3uUrl(
            url = "http://list.test/list.m3u",
            mac = null,
            sourceId = "src-url",
            epgUrl = "http://manual.test/guide.xml",
        )

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals("Știri", controller.state.value.programsFor(live).single().title)
        assertEquals("http://manual.test/guide.xml", remote.lastXmltvUrl)
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun m3uUrlAutoDetectsXtreamEpgFromGetPhp() = runTest {
        val remote = FakeRemote().apply {
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.M3uUrl(
            url = "http://portal.test/get.php?username=u&password=p&type=m3u_plus",
            mac = null,
            sourceId = "src-auto",
        )

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals("Știri", controller.state.value.programsFor(live).single().title)
        assertEquals("http://portal.test/xmltv.php?username=u&password=p", remote.lastXmltvUrl)
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun m3uUrlStoredAutoEpgUrlsSkipPlaylistHeaderFetch() = runTest {
        val remote = FakeRemote().apply {
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Film")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.M3uUrl(
            url = "http://portal.test/get.php?username=u&password=p&type=m3u_plus",
            mac = null,
            sourceId = "src-stored",
            epgUrls = listOf("http://portal.test/xmltv.php?username=u&password=p"),
        )

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals("Film", controller.state.value.programsFor(live).single().title)
        assertEquals("http://portal.test/xmltv.php?username=u&password=p", remote.lastXmltvUrl)
        assertEquals(0, remote.playlistCalls)
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun m3uFileAutoDetectsXtreamEpgFromChannelUrls() = runTest {
        val remote = FakeRemote().apply {
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Documentar")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = Channel(
            id = "live-1",
            name = "One",
            url = "http://stream.test/live/u/p/1.ts",
            tvgId = "pro.ro",
            kind = ChannelKind.LIVE,
        )
        val source = SourceConfig.M3uFile(sourceId = "src-file-auto")

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals("Documentar", controller.state.value.programsFor(live).single().title)
        assertEquals("http://stream.test/xmltv.php?username=u&password=p", remote.lastXmltvUrl)
        assertEquals(0, remote.playlistCalls)
        assertEquals(1, remote.xmltvCalls)
    }

    @Test
    fun m3uFileWithEmbeddedEpgUrlLoadsXmltv() = runTest {
        val remote = FakeRemote().apply {
            xmltvByTvg = mapOf("pro.ro" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "pro.ro")
        val source = SourceConfig.M3uFile(
            sourceId = "src-file",
            epgUrls = listOf("http://epg.test/guide.xml"),
        )

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals("Știri", controller.state.value.programsFor(live).single().title)
        assertEquals("http://epg.test/guide.xml", remote.lastXmltvUrl)
        assertEquals(1, remote.xmltvCalls)
        assertEquals(0, remote.playlistCalls)
    }

    @Test
    fun cachedEpgLoadsOffPrepareAndAvoidsImmediateStalkerBulkFetch() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir"), "jarvis-epg-ctrl-${System.nanoTime()}")
        dir.mkdirs()
        val file = File(dir, "epg-cache.json")
        val now = System.currentTimeMillis()
        val cache = EpgDiskCache(file)
        val first = channel("stalker-live-42", stalker = true)
        val second = channel("stalker-live-43", stalker = true)
        cache.save(
            "src-cache",
            mapOf(
                first.id to listOf(program("Cached News", start = now - 1_000L, end = now + 600_000L)),
                second.id to listOf(program("Cached Movie", start = now - 1_000L, end = now + 600_000L)),
            ),
            savedAtMs = now,
        )
        val remote = FakeRemote()
        val controller = EpgController(remote = remote, scope = this, cache = cache)
        val source = SourceConfig.Stalker("http://portal.test/c/", "AA:BB:CC:DD:EE:FF", "src-cache")

        controller.prepare(source, listOf(first, second))
        advanceUntilIdle()
        assertEquals("Cached News", controller.state.value.programsFor(first).single().title)

        controller.request(first)
        advanceUntilIdle()
        assertEquals(0, remote.stalkerBulkCalls)
        assertEquals(0, remote.stalkerCalls)
        file.parentFile?.deleteRecursively()
    }

    @Test
    fun channelsWithoutTvgIdMatchByNormalizedName() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://epg.test/guide.xml")
            xmltvByNameKey = mapOf("pro tv" to listOf(program("Știri")))
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = null).copy(name = "Pro TV HD")
        val source = SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1")

        controller.prepare(source, listOf(live))
        controller.request(null)
        advanceUntilIdle()

        assertEquals(EpgStatus.READY, controller.state.value.status)
        assertEquals(listOf("Știri"), controller.state.value.programsFor(live).map { it.title })
        assertTrue(remote.lastWanted.isEmpty())
    }

    @Test
    fun manualEpgOverrideTakesPrecedenceAndReloadsOnChange() = runTest {
        val remote = FakeRemote().apply {
            playlistUrls = listOf("http://epg.test/guide.xml")
            xmltvByTvg = mapOf(
                "wrong.ro" to listOf(program("Wrong")),
                "right.ro" to listOf(program("Right")),
                "other.ro" to listOf(program("Other")),
            )
        }
        val controller = EpgController(remote = remote, scope = this, clock = { 10_000L })
        val live = channel("live-1", tvgId = "wrong.ro")
        val source = SourceConfig.M3uUrl("http://list.test/list.m3u", null, "src-1")
        val overrideKey = EpgSourceUrls.epgMapKey("src-1", "live-1")

        controller.prepare(source, listOf(live), mapOf(overrideKey to "Right.RO"))
        controller.request(null)
        advanceUntilIdle()
        assertEquals(listOf("Right"), controller.state.value.programsFor(live).map { it.title })
        assertEquals(setOf("right.ro"), remote.lastWanted)

        controller.prepare(source, listOf(live), mapOf(overrideKey to "other.ro"))
        controller.request(null)
        advanceUntilIdle()
        assertEquals(listOf("Other"), controller.state.value.programsFor(live).map { it.title })
        assertEquals(2, remote.xmltvCalls)
    }
}
