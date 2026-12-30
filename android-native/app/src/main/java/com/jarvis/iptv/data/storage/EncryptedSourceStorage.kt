package com.jarvis.iptv.data.storage

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.CustomCategory
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistoryEntry
import com.jarvis.iptv.data.model.deriveProviderGroups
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
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

@Serializable
private data class ChannelsEnvelope(
    val sourceId: String,
    val channels: List<Channel>,
    val groups: ProviderGroups = ProviderGroups(),
)

@Serializable
private data class ActiveStateEnvelope(
    val activeListIds: Set<String> = emptySet(),
    val currentListId: String? = null,
)

@OptIn(ExperimentalEncodingApi::class)
class EncryptedSourceStorage(
    private val crypto: Crypto,
    private val prefs: KeyValueStore,
    private val filesDir: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val profileScope: () -> String? = { null },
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
        val savedLists = readSavedLists()
        val hiddenGroups = readPref(keyFor(KEY_HIDDEN_GROUPS)) {
            json.decodeFromString(ProviderGroups.serializer(), it)
        } ?: ProviderGroups()
        val history = readHistory()
        val playbackPositions = readPlaybackPositions()
        val activeState = readActiveState()
        val favoritesByList = readFavoritesByList()
        val favoriteChannelsByList = readFavoriteChannelsByList()
        val hiddenGroupsByList = readHiddenGroupsByList()
        val hiddenChannelsByList = readHiddenChannelsByList()
        val customCategories = readCustomCategories()
        val stored = readChannels(source)
        val channels = stored.channels
        val providerGroups = if (stored.groups.isEmpty()) {
            deriveProviderGroups(channels)
        } else {
            stored.groups
        }
        JarvisLog.i(
            "STORAGE loadAll done source=${source?.javaClass?.simpleName ?: "none"} " +
                "channels=${channels.size} favorites=${favorites.size} draft=${draft != null} " +
                "savedLists=${savedLists.size} history=${history.size} " +
                "positions=${playbackPositions.size} categories=${customCategories.size}"
        )
        PersistedData(
            source = source,
            channels = channels,
            favorites = favorites,
            draft = draft,
            providerGroups = providerGroups,
            savedLists = savedLists,
            hiddenGroups = hiddenGroups,
            history = history,
            playbackPositions = playbackPositions,
            activeListIds = activeState.activeListIds,
            currentListId = activeState.currentListId,
            favoritesByList = favoritesByList,
            hiddenGroupsByList = hiddenGroupsByList,
            hiddenChannelsByList = hiddenChannelsByList,
            customCategories = customCategories,
            favoriteChannelsByList = favoriteChannelsByList,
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
        groups: ProviderGroups,
    ) = withContext(io) {
        val redacted = XtreamUrls.redact(source, channels)
        val envelope = ChannelsEnvelope(
            sourceId = source?.sourceId.orEmpty(),
            channels = redacted,
            groups = groups,
        )
        writeEnvelope(filesDir, CHANNELS_FILE, envelope, "saveChannels", channels.size)
        JarvisLog.i("STORAGE saveChannels ok count=${channels.size}")
    }

    override suspend fun saveSavedLists(lists: List<SavedList>) = withContext(io) {
        JarvisLog.i("STORAGE saveSavedLists count=${lists.size}")
        prefs.put(
            KEY_SAVED_LISTS,
            encryptToBase64(json.encodeToString(ListSerializer(SavedList.serializer()), lists)),
        )
    }

    override suspend fun saveHiddenGroups(groups: ProviderGroups) = withContext(io) {
        JarvisLog.i(
            "STORAGE saveHiddenGroups live=${groups.live.size} " +
                "vod=${groups.vod.size} series=${groups.series.size}"
        )
        prefs.put(
            keyFor(KEY_HIDDEN_GROUPS),
            encryptToBase64(json.encodeToString(ProviderGroups.serializer(), groups)),
        )
    }

    override suspend fun saveActiveState(activeListIds: Set<String>, currentListId: String?) = withContext(io) {
        if (activeListIds.isEmpty() && currentListId == null) {
            prefs.remove(keyFor(KEY_ACTIVE_STATE))
        } else {
            val envelope = ActiveStateEnvelope(activeListIds, currentListId)
            prefs.put(
                keyFor(KEY_ACTIVE_STATE),
                encryptToBase64(json.encodeToString(ActiveStateEnvelope.serializer(), envelope)),
            )
        }
    }

    override suspend fun saveFavoritesByList(favorites: Map<String, Set<String>>) = withContext(io) {
        if (favorites.isEmpty()) {
            prefs.remove(keyFor(KEY_FAVORITES_BY_LIST))
        } else {
            prefs.put(
                keyFor(KEY_FAVORITES_BY_LIST),
                encryptToBase64(
                    json.encodeToString(
                        MapSerializer(String.serializer(), SetSerializer(String.serializer())),
                        favorites,
                    ),
                ),
            )
        }
    }

    override suspend fun saveFavoriteChannelsByList(channels: Map<String, List<Channel>>) = withContext(io) {
        val cleaned = channels.filterValues { it.isNotEmpty() }
        if (cleaned.isEmpty()) {
            prefs.remove(keyFor(KEY_FAVORITE_CHANNELS_BY_LIST))
        } else {
            prefs.put(
                keyFor(KEY_FAVORITE_CHANNELS_BY_LIST),
                encryptToBase64(
                    json.encodeToString(
                        MapSerializer(String.serializer(), ListSerializer(Channel.serializer())),
                        cleaned,
                    ),
                ),
            )
        }
        JarvisLog.i("STORAGE saveFavoriteChannelsByList lists=${cleaned.size} count=${cleaned.values.sumOf { it.size }}")
    }

    override suspend fun saveHiddenGroupsByList(groups: Map<String, ProviderGroups>) = withContext(io) {
        if (groups.isEmpty()) {
            prefs.remove(keyFor(KEY_HIDDEN_GROUPS_BY_LIST))
        } else {
            prefs.put(
                keyFor(KEY_HIDDEN_GROUPS_BY_LIST),
                encryptToBase64(
                    json.encodeToString(
                        MapSerializer(String.serializer(), ProviderGroups.serializer()),
                        groups,
                    ),
                ),
            )
        }
    }

    override suspend fun saveHiddenChannelsByList(hidden: Map<String, Set<String>>) = withContext(io) {
        if (hidden.isEmpty()) {
            prefs.remove(keyFor(KEY_HIDDEN_CHANNELS_BY_LIST))
        } else {
            prefs.put(
                keyFor(KEY_HIDDEN_CHANNELS_BY_LIST),
                encryptToBase64(
                    json.encodeToString(
                        MapSerializer(String.serializer(), SetSerializer(String.serializer())),
                        hidden,
                    ),
                ),
            )
        }
    }

    override suspend fun saveCustomCategories(categories: List<CustomCategory>) = withContext(io) {
        if (categories.isEmpty()) {
            prefs.remove(keyFor(KEY_CUSTOM_CATEGORIES))
        } else {
            prefs.put(
                keyFor(KEY_CUSTOM_CATEGORIES),
                encryptToBase64(
                    json.encodeToString(ListSerializer(CustomCategory.serializer()), categories),
                ),
            )
        }
        JarvisLog.i("STORAGE saveCustomCategories count=${categories.size}")
    }

    override suspend fun saveHistory(entries: List<WatchHistoryEntry>) = withContext(io) {
        JarvisLog.i("STORAGE saveHistory count=${entries.size}")
        prefs.put(
            keyFor(KEY_HISTORY),
            encryptToBase64(json.encodeToString(ListSerializer(WatchHistoryEntry.serializer()), entries)),
        )
    }

    override suspend fun savePlaybackPositions(entries: List<PlaybackPositionEntry>) = withContext(io) {
        JarvisLog.i("STORAGE savePlaybackPositions count=${entries.size}")
        prefs.put(
            keyFor(KEY_PLAYBACK_POSITIONS),
            encryptToBase64(
                json.encodeToString(ListSerializer(PlaybackPositionEntry.serializer()), entries),
            ),
        )
    }

    override suspend fun saveListChannels(
        list: SavedList,
        channels: List<Channel>,
        groups: ProviderGroups,
    ) = withContext(io) {
        if (!isValidListId(list.id)) {
            throw IOException("Invalid saved list id")
        }
        val redacted = XtreamUrls.redact(list.source, channels)
        val envelope = ChannelsEnvelope(
            sourceId = list.source.sourceId,
            channels = redacted,
            groups = groups,
        )
        val dir = File(filesDir, LISTS_DIR)
        writeEnvelope(dir, "${list.id}.enc", envelope, "saveListChannels", channels.size)
        JarvisLog.i("STORAGE saveListChannels ok id=${list.id} count=${channels.size}")
    }

    override suspend fun loadListChannels(list: SavedList): StoredChannels? = withContext(io) {
        if (!isValidListId(list.id)) {
            warn("loadListChannels invalid id")
            return@withContext null
        }
        val file = File(File(filesDir, LISTS_DIR), "${list.id}.enc")
        if (!file.exists()) {
            warn("loadListChannels missing file id=${list.id}")
            return@withContext null
        }
        try {
            val plain = crypto.decrypt(file.readBytes()).toString(Charsets.UTF_8)
            val envelope = json.decodeFromString(ChannelsEnvelope.serializer(), plain)
            if (envelope.sourceId != list.source.sourceId) {
                warn("loadListChannels source mismatch id=${list.id}")
                return@withContext null
            }
            val channels = XtreamUrls.restore(list.source, envelope.channels)
            val groups = if (envelope.groups.isEmpty()) {
                deriveProviderGroups(channels)
            } else {
                envelope.groups
            }
            StoredChannels(channels, groups)
        } catch (error: Exception) {
            warn("loadListChannels failed id=${list.id} (${error.javaClass.simpleName})")
            null
        }
    }

    override suspend fun deleteListChannels(listId: String) = withContext(io) {
        if (!isValidListId(listId)) {
            warn("deleteListChannels invalid id")
            return@withContext
        }
        val dir = File(filesDir, LISTS_DIR)
        File(dir, "$listId.enc").delete()
        File(dir, "$listId.enc.tmp").delete()
        JarvisLog.i("STORAGE deleteListChannels id=$listId")
    }

    override suspend fun saveFavorites(ids: Set<String>) = withContext(io) {
        JarvisLog.i("STORAGE saveFavorites count=${ids.size}")
        prefs.put(
            keyFor(KEY_FAVORITES),
            json.encodeToString(SetSerializer(String.serializer()), ids),
        )
    }

    override suspend fun clearSourceAndChannels() {
        withContext(io) {
            JarvisLog.i("STORAGE clearSourceAndChannels")
            prefs.remove(KEY_SOURCE)
            File(filesDir, CHANNELS_FILE).delete()
            File(filesDir, "$CHANNELS_FILE.tmp").delete()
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

    private fun keyFor(baseKey: String): String {
        val scope = profileScope()?.trim().orEmpty()
        return if (scope.isEmpty() || scope == "default") baseKey else "$baseKey.profile.$scope"
    }

    private fun readFavorites(): Set<String> {
        val stored = prefs.get(keyFor(KEY_FAVORITES)) ?: return emptySet()
        return try {
            json.decodeFromString(SetSerializer(String.serializer()), stored)
        } catch (error: Exception) {
            warn("Failed to read $KEY_FAVORITES (${error.javaClass.simpleName})")
            emptySet()
        }
    }

    private fun readSavedLists(): List<SavedList> =
        readPref(KEY_SAVED_LISTS) {
            json.decodeFromString(ListSerializer(SavedList.serializer()), it)
        }.orEmpty()

    private fun readHistory(): List<WatchHistoryEntry> =
        readPref(keyFor(KEY_HISTORY)) {
            json.decodeFromString(ListSerializer(WatchHistoryEntry.serializer()), it)
        }.orEmpty()

    private fun readPlaybackPositions(): List<PlaybackPositionEntry> =
        readPref(keyFor(KEY_PLAYBACK_POSITIONS)) {
            json.decodeFromString(ListSerializer(PlaybackPositionEntry.serializer()), it)
        }.orEmpty()

    private fun readActiveState(): ActiveStateEnvelope =
        readPref(keyFor(KEY_ACTIVE_STATE)) {
            json.decodeFromString(ActiveStateEnvelope.serializer(), it)
        } ?: ActiveStateEnvelope()

    private fun readFavoritesByList(): Map<String, Set<String>> =
        readPref(keyFor(KEY_FAVORITES_BY_LIST)) {
            json.decodeFromString(
                MapSerializer(String.serializer(), SetSerializer(String.serializer())),
                it,
            )
        } ?: emptyMap()

    private fun readFavoriteChannelsByList(): Map<String, List<Channel>> =
        readPref(keyFor(KEY_FAVORITE_CHANNELS_BY_LIST)) {
            json.decodeFromString(
                MapSerializer(String.serializer(), ListSerializer(Channel.serializer())),
                it,
            )
        } ?: emptyMap()

    private fun readHiddenGroupsByList(): Map<String, ProviderGroups> =
        readPref(keyFor(KEY_HIDDEN_GROUPS_BY_LIST)) {
            json.decodeFromString(
                MapSerializer(String.serializer(), ProviderGroups.serializer()),
                it,
            )
        } ?: emptyMap()

    private fun readHiddenChannelsByList(): Map<String, Set<String>> =
        readPref(keyFor(KEY_HIDDEN_CHANNELS_BY_LIST)) {
            json.decodeFromString(
                MapSerializer(String.serializer(), SetSerializer(String.serializer())),
                it,
            )
        } ?: emptyMap()

    private fun readCustomCategories(): List<CustomCategory> =
        readPref(keyFor(KEY_CUSTOM_CATEGORIES)) {
            json.decodeFromString(ListSerializer(CustomCategory.serializer()), it)
        }.orEmpty()

    private fun writeEnvelope(
        dir: File,
        fileName: String,
        envelope: ChannelsEnvelope,
        label: String,
        count: Int,
    ) {
        val plain = json.encodeToString(ChannelsEnvelope.serializer(), envelope)
        val encrypted = crypto.encrypt(plain.toByteArray(Charsets.UTF_8))
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, fileName)
        val temp = File(dir, "$fileName.tmp")
        temp.writeBytes(encrypted)
        if (!temp.renameTo(target)) {
            temp.delete()
            JarvisLog.w("STORAGE $label rename failed count=$count")
            throw IOException("Failed to atomically replace $fileName")
        }
        JarvisLog.i("STORAGE $label ok count=$count bytes=${encrypted.size}")
    }

    private fun isValidListId(id: String): Boolean = LIST_ID_RE.matches(id)

    private fun readChannels(source: SourceConfig?): StoredChannels {
        val file = File(filesDir, CHANNELS_FILE)
        if (!file.exists()) return StoredChannels(emptyList(), ProviderGroups())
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
                    StoredChannels(emptyList(), ProviderGroups())
                } else {
                    StoredChannels(
                        channels = XtreamUrls.restore(source, envelope.channels),
                        groups = envelope.groups,
                    )
                }
            } else {
                // Legacy plain-list file: only safe to restore when a source exists.
                if (source == null) {
                    StoredChannels(emptyList(), ProviderGroups())
                } else {
                    val channels = json.decodeFromString(ListSerializer(Channel.serializer()), plain)
                    val restored = XtreamUrls.restore(source, channels)
                    StoredChannels(restored, deriveProviderGroups(restored))
                }
            }
        } catch (error: Exception) {
            warn("Failed to read $CHANNELS_FILE (${error.javaClass.simpleName})")
            StoredChannels(emptyList(), ProviderGroups())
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
        const val KEY_SAVED_LISTS = "jarvis.lists.v1"
        const val KEY_HIDDEN_GROUPS = "jarvis.hidden.groups.v1"
        const val KEY_HISTORY = "jarvis.history.v1"
        const val KEY_PLAYBACK_POSITIONS = "jarvis.playback.v1"
        const val KEY_ACTIVE_STATE = "jarvis.active.state.v1"
        const val KEY_FAVORITES_BY_LIST = "jarvis.favorites.byList.v1"
        const val KEY_FAVORITE_CHANNELS_BY_LIST = "jarvis.favorites.channels.byList.v1"
        const val KEY_HIDDEN_GROUPS_BY_LIST = "jarvis.hiddenGroups.byList.v1"
        const val KEY_HIDDEN_CHANNELS_BY_LIST = "jarvis.hiddenChannels.byList.v1"
        const val KEY_CUSTOM_CATEGORIES = "jarvis.customCategories.v1"
        const val CHANNELS_FILE = "channels.enc"
        const val LISTS_DIR = "lists"
        val LIST_ID_RE = Regex("^[A-Za-z0-9_-]{1,80}$")
    }
}
