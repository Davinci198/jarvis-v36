package com.jarvis.iptv.data.storage

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.remote.XtreamUrls
import com.jarvis.iptv.util.JarvisLog
import java.io.File
import java.io.IOException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
private data class ChannelsEnvelope(
    val sourceId: String,
    val channels: List<Channel>,
)

@OptIn(ExperimentalEncodingApi::class)
class EncryptedSourceStorage(
    private val crypto: Crypto,
    private val prefs: KeyValueStore,
    private val filesDir: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SourceStorage {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun loadAll(): PersistedData = withContext(io) {
        JarvisLog.i("STORAGE loadAll start")
        val source = readPref(KEY_SOURCE) {
            json.decodeFromString(SourceConfig.serializer(), it)
        }
        val draft = readPref(KEY_DRAFT) {
            json.decodeFromString(FormDraft.serializer(), it)
        }
        val favorites = readFavorites()
        val channels = readChannels(source)
        JarvisLog.i(
            "STORAGE loadAll done source=${source?.javaClass?.simpleName ?: "none"} " +
                "channels=${channels.size} favorites=${favorites.size} draft=${draft != null}"
        )
        PersistedData(
            source = source,
            channels = channels,
            favorites = favorites,
            draft = draft,
        )
    }

    override suspend fun saveDraft(draft: FormDraft) = withContext(io) {
        JarvisLog.i("STORAGE saveDraft mode=${draft.mode} portalSet=${draft.portal.isNotBlank()} macSet=${draft.mac.isNotBlank()}")
        prefs.put(
            KEY_DRAFT,
            encryptToBase64(json.encodeToString(FormDraft.serializer(), draft)),
        )
    }

    override suspend fun saveSource(source: SourceConfig?) = withContext(io) {
        if (source == null) {
            JarvisLog.i("STORAGE saveSource clear")
            prefs.remove(KEY_SOURCE)
        } else {
            JarvisLog.i("STORAGE saveSource type=${source.javaClass.simpleName}")
            prefs.put(
                KEY_SOURCE,
                encryptToBase64(json.encodeToString(SourceConfig.serializer(), source)),
            )
        }
    }

    override suspend fun saveChannels(
        source: SourceConfig?,
        channels: List<Channel>,
    ) = withContext(io) {
        val redacted = XtreamUrls.redact(source, channels)
        val envelope = ChannelsEnvelope(
            sourceId = source?.sourceId.orEmpty(),
            channels = redacted,
        )
        val plain = json.encodeToString(ChannelsEnvelope.serializer(), envelope)
        val encrypted = crypto.encrypt(plain.toByteArray(Charsets.UTF_8))
        if (!filesDir.exists()) filesDir.mkdirs()
        val target = File(filesDir, CHANNELS_FILE)
        val temp = File(filesDir, CHANNELS_TMP_FILE)
        temp.writeBytes(encrypted)
        if (!temp.renameTo(target)) {
            temp.delete()
            JarvisLog.w("STORAGE saveChannels rename failed count=${channels.size}")
            throw IOException("Failed to atomically replace $CHANNELS_FILE")
        }
        JarvisLog.i("STORAGE saveChannels ok count=${channels.size} bytes=${encrypted.size}")
    }

    override suspend fun saveFavorites(ids: Set<String>) = withContext(io) {
        JarvisLog.i("STORAGE saveFavorites count=${ids.size}")
        prefs.put(
            KEY_FAVORITES,
            json.encodeToString(SetSerializer(String.serializer()), ids),
        )
    }

    override suspend fun clearSourceAndChannels() {
        withContext(io) {
            JarvisLog.i("STORAGE clearSourceAndChannels")
            prefs.remove(KEY_SOURCE)
            File(filesDir, CHANNELS_FILE).delete()
            File(filesDir, CHANNELS_TMP_FILE).delete()
        }
    }

    private fun <T> readPref(key: String, decode: (String) -> T): T? {
        val encoded = prefs.get(key) ?: return null
        return try {
            val plain = crypto.decrypt(Base64.Default.decode(encoded))
                .toString(Charsets.UTF_8)
            decode(plain)
        } catch (error: Exception) {
            warn("Failed to read $key (${error.javaClass.simpleName})")
            null
        }
    }

    private fun readFavorites(): Set<String> {
        val stored = prefs.get(KEY_FAVORITES) ?: return emptySet()
        return try {
            json.decodeFromString(SetSerializer(String.serializer()), stored)
        } catch (error: Exception) {
            warn("Failed to read $KEY_FAVORITES (${error.javaClass.simpleName})")
            emptySet()
        }
    }

    private fun readChannels(source: SourceConfig?): List<Channel> {
        val file = File(filesDir, CHANNELS_FILE)
        if (!file.exists()) return emptyList()
        return try {
            val plain = crypto.decrypt(file.readBytes()).toString(Charsets.UTF_8)
            val envelope = try {
                json.decodeFromString(ChannelsEnvelope.serializer(), plain)
            } catch (_: Exception) {
                null
            }
            if (envelope != null) {
                if (source == null || envelope.sourceId != source.sourceId) {
                    // Channels belong to a different source generation; never restore
                    // them against another source's credentials.
                    warn("Discarding $CHANNELS_FILE for mismatched source")
                    emptyList()
                } else {
                    XtreamUrls.restore(source, envelope.channels)
                }
            } else {
                // Legacy plain-list file: only safe to restore when a source exists.
                if (source == null) {
                    emptyList()
                } else {
                    val channels = json.decodeFromString(ListSerializer(Channel.serializer()), plain)
                    XtreamUrls.restore(source, channels)
                }
            }
        } catch (error: Exception) {
            warn("Failed to read $CHANNELS_FILE (${error.javaClass.simpleName})")
            emptyList()
        }
    }

    private fun encryptToBase64(plainJson: String): String =
        Base64.Default.encode(crypto.encrypt(plainJson.toByteArray(Charsets.UTF_8)))

    private fun warn(message: String) {
        JarvisLog.w("STORAGE $message")
    }

    private companion object {
        const val KEY_SOURCE = "jarvis.source.v3"
        const val KEY_DRAFT = "jarvis.draft.v1"
        const val KEY_FAVORITES = "jarvis.favorites.v1"
        const val CHANNELS_FILE = "channels.enc"
        const val CHANNELS_TMP_FILE = "channels.enc.tmp"
    }
}
