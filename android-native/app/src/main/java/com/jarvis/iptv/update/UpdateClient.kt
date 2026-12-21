package com.jarvis.iptv.update

import com.jarvis.iptv.util.AppMessages
import com.jarvis.iptv.util.JarvisLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class UpdateClient(
    private val http: OkHttpClient = defaultClient(),
    private val releasesUrl: String = LATEST_RELEASE_URL,
    private val requireHttps: Boolean = true,
) {
    suspend fun checkForUpdate(currentVersionCode: Long): Result<UpdateInfo?> =
        withContext(Dispatchers.IO) {
            try {
                JarvisLog.i("UPDATE check start")
                val request = Request.Builder()
                    .url(releasesUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "JARVIS-IPTV-Updater")
                    .build()
                http.newCall(request).execute().use { response ->
                    if (response.code == 404) {
                        throw UpdateException(AppMessages.t("There is no published version to update to yet.", "Nu există încă o versiune publicată pentru actualizare."))
                    }
                    if (!response.isSuccessful) {
                        throw UpdateException(AppMessages.t("The update server responded with HTTP ${response.code}.", "Serverul de actualizări a răspuns HTTP ${response.code}."))
                    }
                    val body = response.body?.string().orEmpty()
                    val info = parseLatestRelease(body, currentVersionCode)
                    JarvisLog.i(
                        "UPDATE check ok available=${info != null} latest=${info?.versionCode ?: 0}"
                    )
                    Result.success(info)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                JarvisLog.e("UPDATE check failed", error)
                Result.failure(error)
            }
        }

    suspend fun downloadUpdate(
        info: UpdateInfo,
        destination: File,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val temp = File(destination.parentFile, "${destination.name}.tmp")
        try {
            if (requireHttps && !info.apkUrl.startsWith("https://")) {
                throw UpdateException(AppMessages.t("The update URL is not HTTPS.", "URL-ul actualizării nu este HTTPS."))
            }
            destination.parentFile?.mkdirs()
            JarvisLog.i(
                "UPDATE download start version=${info.versionCode} size=${info.sizeBytes ?: 0}"
            )
            val request = Request.Builder()
                .url(info.apkUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "JARVIS-IPTV-Updater")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw UpdateException(AppMessages.t("Download failed with HTTP ${response.code}.", "Descărcarea a eșuat cu HTTP ${response.code}."))
                }
                val body = response.body ?: throw UpdateException(AppMessages.t("Empty response from the server.", "Răspuns gol de la server."))
                val total = body.contentLength().takeIf { it > 0 } ?: info.sizeBytes ?: -1L
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPercent = -1
                temp.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (total > 0) {
                                val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                    output.flush()
                }
                if (info.sizeBytes != null && info.sizeBytes > 0 && downloaded != info.sizeBytes) {
                    throw UpdateException(
                        AppMessages.t(
                            "Incomplete download ($downloaded / ${info.sizeBytes} bytes).",
                            "Descărcare incompletă ($downloaded / ${info.sizeBytes} bytes).",
                        )
                    )
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (!info.sha256.isNullOrBlank() &&
                    !actualHash.equals(info.sha256, ignoreCase = true)
                ) {
                    throw UpdateException(AppMessages.t("SHA-256 verification of the update failed.", "Verificarea SHA-256 a actualizării a eșuat."))
                }
                if (destination.exists()) destination.delete()
                if (!temp.renameTo(destination)) {
                    temp.copyTo(destination, overwrite = true)
                    temp.delete()
                }
                JarvisLog.i(
                    "UPDATE download ok version=${info.versionCode} bytes=$downloaded"
                )
                onProgress(100)
                Result.success(destination)
            }
        } catch (error: CancellationException) {
            runCatching { temp.delete() }
            throw error
        } catch (error: Exception) {
            runCatching { temp.delete() }
            JarvisLog.e("UPDATE download failed", error)
            Result.failure(error)
        }
    }

    companion object {
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/Davinci198/jarvis-v36/releases/latest"
        private val TAG_VERSION = Regex("""^v?(\d+)""", RegexOption.IGNORE_CASE)
        private val TRUSTED_APK_PREFIX =
            "https://github.com/Davinci198/jarvis-v36/releases/download/"

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun parseLatestRelease(jsonText: String, currentVersionCode: Long): UpdateInfo? {
            val root = Json.parseToJsonElement(jsonText) as? JsonObject ?: return null
            if (root.bool("draft") == true || root.bool("prerelease") == true) return null
            val tag = root.string("tag_name").orEmpty().trim()
            val versionCode = TAG_VERSION.find(tag)?.groupValues?.get(1)?.toIntOrNull()
                ?: return null
            if (versionCode.toLong() <= currentVersionCode) return null
            val assets = root["assets"] as? JsonArray ?: return null
            val apkAsset = assets
                .mapNotNull { it as? JsonObject }
                .firstOrNull { asset ->
                    asset.string("name")?.endsWith(".apk", ignoreCase = true) == true
                }
                ?: return null
            val apkUrl = apkAsset.string("browser_download_url").orEmpty()
            if (!apkUrl.startsWith(TRUSTED_APK_PREFIX)) {
                throw UpdateException(AppMessages.t("The APK asset is not from the official release.", "Asset-ul APK nu provine din release-ul oficial."))
            }
            val digest = apkAsset.string("digest")
            val sha256 = digest
                ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                ?.substringAfter(":")
                ?.takeIf { it.length == 64 }
            val versionName = tag.removePrefix("v").removePrefix("V").ifEmpty {
                versionCode.toString()
            }
            return UpdateInfo(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                sizeBytes = apkAsset.long("size"),
                sha256 = sha256,
                notes = root.string("body")?.trim()?.takeIf { it.isNotEmpty() },
                releaseUrl = root.string("html_url"),
            )
        }

        private fun JsonObject.string(name: String): String? =
            (this[name] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.bool(name: String): Boolean? =
            (this[name] as? JsonPrimitive)?.booleanOrNull

        private fun JsonObject.long(name: String): Long? =
            (this[name] as? JsonPrimitive)?.longOrNull
    }
}
