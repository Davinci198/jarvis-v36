package com.jarvis.iptv.update

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class UpdateClientTest {
    private val releaseJson = """
        {
          "tag_name": "v39",
          "draft": false,
          "prerelease": false,
          "body": "Fix player and groups",
          "html_url": "https://github.com/Davinci198/jarvis-v36/releases/tag/v39",
          "assets": [
            {
              "name": "jarvis-iptv-39.0.0.apk",
              "browser_download_url": "https://github.com/Davinci198/jarvis-v36/releases/download/v39/jarvis-iptv-39.0.0.apk",
              "size": 12345,
              "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parseLatestReleaseReturnsNewerApk() {
        val info = UpdateClient.parseLatestRelease(releaseJson, currentVersionCode = 38)

        assertNotNull(info)
        assertEquals(39, info?.versionCode)
        assertEquals("39", info?.versionName)
        assertEquals(12345L, info?.sizeBytes)
        assertEquals("a".repeat(64), info?.sha256)
        assertEquals("Fix player and groups", info?.notes)
    }

    @Test
    fun parseLatestReleaseSkipsSameOrOlderVersion() {
        assertNull(UpdateClient.parseLatestRelease(releaseJson, currentVersionCode = 39))
        assertNull(UpdateClient.parseLatestRelease(releaseJson, currentVersionCode = 40))
    }

    @Test
    fun parseLatestReleaseSkipsPrereleaseAndUntrustedAsset() {
        assertNull(
            UpdateClient.parseLatestRelease(
                releaseJson.replace("\"prerelease\": false", "\"prerelease\": true"),
                currentVersionCode = 38,
            )
        )
        val untrusted = releaseJson.replace(
            "https://github.com/Davinci198/jarvis-v36/releases/download/v39/",
            "https://evil.example/",
        )
        val result = runCatching {
            UpdateClient.parseLatestRelease(untrusted, currentVersionCode = 38)
        }
        assertTrue(result.isFailure)
    }

    @Test
    fun checkForUpdateUsesGitHubReleaseEndpoint() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(releaseJson))
        server.start()
        try {
            val client = UpdateClient(
                http = OkHttpClient(),
                releasesUrl = server.url("/releases/latest").toString(),
            )
            val info = client.checkForUpdate(38).getOrThrow()
            assertEquals(39, info?.versionCode)
            val request = server.takeRequest(5, TimeUnit.SECONDS)
            assertEquals("/releases/latest", request?.path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloadUpdateVerifiesDigestAndWritesFile() = runBlocking {
        val payload = ByteArray(64 * 1024) { index -> (index % 251).toByte() }
        val sha = MessageDigest.getInstance("SHA-256")
            .digest(payload)
            .joinToString("") { "%02x".format(it) }
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        server.start()
        val dir = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "jarvis-update-test-${System.nanoTime()}")
        val destination = File(dir, "app.apk")
        try {
            val client = UpdateClient(
                http = OkHttpClient(),
                releasesUrl = server.url("/latest").toString(),
                requireHttps = false,
            )
            val info = UpdateInfo(
                versionCode = 39,
                versionName = "39",
                apkUrl = server.url("/download/app.apk").toString(),
                sizeBytes = payload.size.toLong(),
                sha256 = sha,
                notes = null,
                releaseUrl = null,
            )
            val progress = mutableListOf<Int>()
            val file = client.downloadUpdate(info, destination) { progress += it }.getOrThrow()
            assertTrue(file.exists())
            assertEquals(payload.size.toLong(), file.length())
            assertEquals(100, progress.last())
            assertFalse(File(dir, "app.apk.tmp").exists())
        } finally {
            server.shutdown()
            dir.deleteRecursively()
        }
    }

    @Test
    fun downloadUpdateRejectsDigestMismatch() = runBlocking {
        val payload = "not-the-right-apk".toByteArray()
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        server.start()
        val dir = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "jarvis-update-bad-${System.nanoTime()}")
        val destination = File(dir, "app.apk")
        try {
            val client = UpdateClient(
                http = OkHttpClient(),
                releasesUrl = server.url("/latest").toString(),
                requireHttps = false,
            )
            val info = UpdateInfo(
                versionCode = 39,
                versionName = "39",
                apkUrl = server.url("/download/app.apk").toString(),
                sizeBytes = payload.size.toLong(),
                sha256 = "0".repeat(64),
                notes = null,
                releaseUrl = null,
            )
            val result = client.downloadUpdate(info, destination) {}
            assertTrue(result.isFailure)
            assertFalse(destination.exists())
            assertFalse(File(dir, "app.apk.tmp").exists())
        } finally {
            server.shutdown()
            dir.deleteRecursively()
        }
    }
}
