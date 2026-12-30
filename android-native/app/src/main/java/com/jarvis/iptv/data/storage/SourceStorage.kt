package com.jarvis.iptv.data.storage

import com.jarvis.iptv.data.model.Channel
import com.jarvis.iptv.data.model.CustomCategory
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
    val activeListIds: Set<String> = emptySet(),
    val currentListId: String? = null,
    val favoritesByList: Map<String, Set<String>> = emptyMap(),
    val hiddenGroupsByList: Map<String, ProviderGroups> = emptyMap(),
    val hiddenChannelsByList: Map<String, Set<String>> = emptyMap(),
    val customCategories: List<CustomCategory> = emptyList(),
    val favoriteChannelsByList: Map<String, List<Channel>> = emptyMap(),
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
    suspend fun saveActiveState(activeListIds: Set<String>, currentListId: String?)
    suspend fun saveFavoritesByList(favorites: Map<String, Set<String>>)
    suspend fun saveFavoriteChannelsByList(channels: Map<String, List<Channel>>)
    suspend fun saveHiddenGroupsByList(groups: Map<String, ProviderGroups>)
    suspend fun saveHiddenChannelsByList(hidden: Map<String, Set<String>>)
    suspend fun saveCustomCategories(categories: List<CustomCategory>) {}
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
