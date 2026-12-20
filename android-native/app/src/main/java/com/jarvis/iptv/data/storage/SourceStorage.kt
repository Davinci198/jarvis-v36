package com.jarvis.iptv.data.storage

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.FormDraft
import com.jarvis.iptv.data.model.PlaybackPositionEntry
import com.jarvis.iptv.data.model.ProviderGroups
import com.jarvis.iptv.data.model.SavedList
import com.jarvis.iptv.data.model.SourceConfig
import com.jarvis.iptv.data.model.WatchHistoryEntry

data class StoredChannels(
    val channels: List<Channel>,
    val groups: ProviderGroups,
)

data class PersistedData(
    val source: SourceConfig?,
    val channels: List<Channel>,
    val favorites: Set<String>,
    val draft: FormDraft?,
    val providerGroups: ProviderGroups = ProviderGroups(),
    val savedLists: List<SavedList> = emptyList(),
    val hiddenGroups: ProviderGroups = ProviderGroups(),
    val history: List<WatchHistoryEntry> = emptyList(),
    val playbackPositions: List<PlaybackPositionEntry> = emptyList(),
)

interface SourceStorage {
    suspend fun loadAll(): PersistedData
    suspend fun saveDraft(draft: FormDraft)
    suspend fun saveSource(source: SourceConfig?)
    suspend fun saveChannels(
        source: SourceConfig?,
        channels: List<Channel>,
        groups: ProviderGroups = ProviderGroups(),
    )
    suspend fun saveFavorites(ids: Set<String>)
    suspend fun saveHiddenGroups(groups: ProviderGroups)
    suspend fun saveHistory(entries: List<WatchHistoryEntry>)
    suspend fun savePlaybackPositions(entries: List<PlaybackPositionEntry>)
    suspend fun clearSourceAndChannels()
    suspend fun saveSavedLists(lists: List<SavedList>)
    suspend fun saveListChannels(
        list: SavedList,
        channels: List<Channel>,
        groups: ProviderGroups = ProviderGroups(),
    )
    suspend fun loadListChannels(list: SavedList): StoredChannels?
    suspend fun deleteListChannels(listId: String)
}
