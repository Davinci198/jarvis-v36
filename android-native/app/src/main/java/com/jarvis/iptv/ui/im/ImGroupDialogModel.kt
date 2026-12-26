package com.jarvis.iptv.ui.im

import com.jarvis.iptv.data.model.ChannelKind
import com.jarvis.iptv.data.model.ResolvedCustomCategory
import com.jarvis.iptv.data.settings.GroupSelection
import com.jarvis.iptv.ui.channels.ChannelFilters

enum class ImGroupTab(val kind: ChannelKind) {
    LIVE(ChannelKind.LIVE),
    MOVIES(ChannelKind.VOD),
    SERIES(ChannelKind.SERIES),
    ;

    companion object {
        fun forKind(kind: ChannelKind): ImGroupTab = entries.first { it.kind == kind }
        fun next(tab: ImGroupTab, delta: Int): ImGroupTab {
            val base = tab.ordinal
            return entries[((base + delta) % entries.size + entries.size) % entries.size]
        }
    }
}

enum class ImGroupZone { HEADER, TABS, LIST }

enum class ImGroupKey { UP, DOWN, LEFT, RIGHT, CENTER, BACK }

sealed interface ImGroupRowAction {
    data object Manage : ImGroupRowAction
    data object Done : ImGroupRowAction
    data object SelectAll : ImGroupRowAction
    data object OpenFavorites : ImGroupRowAction
    data class SelectGroup(val group: String) : ImGroupRowAction
    data class OpenCategory(val categoryId: String) : ImGroupRowAction
    data object CreateCategory : ImGroupRowAction
    data class ToggleHidden(val group: String) : ImGroupRowAction
    data object HideAll : ImGroupRowAction
    data object ShowAll : ImGroupRowAction
}

data class ImGroupRow(
    val action: ImGroupRowAction,
    val group: String = "",
    val count: Int = 0,
    val selected: Boolean = false,
    val hidden: Boolean = false,
    val categoryName: String = "",
)

data class ImGroupDialogState(
    val tab: ImGroupTab,
    val manage: Boolean = false,
    val zone: ImGroupZone = ImGroupZone.LIST,
    val index: Int = 0,
)

data class ImGroupNavResult(
    val state: ImGroupDialogState,
    val dismissed: Boolean = false,
    val activate: ImGroupRow? = null,
    val tabChanged: Boolean = false,
)

fun GroupSelection.groupForKind(kind: ChannelKind): String = when (kind) {
    ChannelKind.LIVE -> live
    ChannelKind.VOD -> movies
    ChannelKind.SERIES -> series
}

object ImGroupDialogModel {
    fun activeSelectionFor(selection: String, visibleGroups: List<String>): String {
        val trimmed = selection.trim()
        return when {
            trimmed.isEmpty() || trimmed == ChannelFilters.ALL -> ChannelFilters.ALL
            trimmed in visibleGroups -> trimmed
            else -> ChannelFilters.ALL
        }
    }

    fun buildRows(
        tab: ImGroupTab,
        manage: Boolean,
        allGroups: List<String>,
        visibleGroups: List<String>,
        hiddenGroups: Set<String>,
        counts: Map<String, Int>,
        allCount: Int,
        activeSelection: String,
        categories: List<ResolvedCustomCategory>,
        favoriteCount: Int = 0,
    ): List<ImGroupRow> {
        val tabKind = tab.kind
        return if (manage) {
            buildList {
                add(ImGroupRow(ImGroupRowAction.Done))
                allGroups
                    .filter { it.isNotBlank() && it != ChannelFilters.ALL }
                    .forEach { group ->
                        add(
                            ImGroupRow(
                                action = ImGroupRowAction.ToggleHidden(group),
                                group = group,
                                count = counts[group] ?: 0,
                                hidden = group in hiddenGroups,
                            ),
                        )
                    }
                add(ImGroupRow(ImGroupRowAction.HideAll))
                add(ImGroupRow(ImGroupRowAction.ShowAll))
            }
        } else {
            buildList {
                categories
                    .sortedByDescending { it.category.createdAt }
                    .forEach { category ->
                        add(
                            ImGroupRow(
                                action = ImGroupRowAction.OpenCategory(category.id),
                                categoryName = category.name,
                                count = category.entries.size,
                            ),
                        )
                    }
                add(ImGroupRow(ImGroupRowAction.CreateCategory))
                add(ImGroupRow(ImGroupRowAction.Manage))
                add(
                    ImGroupRow(
                        action = ImGroupRowAction.SelectAll,
                        count = allCount,
                        selected = activeSelection == ChannelFilters.ALL,
                    ),
                )
                add(
                    ImGroupRow(
                        action = ImGroupRowAction.OpenFavorites,
                        count = favoriteCount,
                    ),
                )
                visibleGroups.forEach { group ->
                    add(
                        ImGroupRow(
                            action = ImGroupRowAction.SelectGroup(group),
                            group = group,
                            count = counts[group] ?: 0,
                            selected = activeSelection == group,
                        ),
                    )
                }
            }
        }
    }

    fun initialIndex(
        rows: List<ImGroupRow>,
        manage: Boolean,
        activeSelection: String,
    ): Int {
        if (rows.isEmpty()) return 0
        if (manage) return 0
        val selectedGroup = rows.indexOfFirst {
            it.action is ImGroupRowAction.SelectGroup &&
                (it.action as ImGroupRowAction.SelectGroup).group == activeSelection
        }
        if (selectedGroup >= 0) return selectedGroup
        val all = rows.indexOfFirst { it.action is ImGroupRowAction.SelectAll }
        return if (all >= 0) all else 0
    }

    fun onKey(
        state: ImGroupDialogState,
        key: ImGroupKey,
        rowsForTab: (ImGroupTab, Boolean) -> List<ImGroupRow>,
        activeSelectionForTab: (ImGroupTab) -> String,
    ): ImGroupNavResult {
        val rows = rowsForTab(state.tab, state.manage)
        val safeIndex = state.index.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        return when (key) {
            ImGroupKey.BACK -> {
                if (state.manage) {
                    val nextRows = rowsForTab(state.tab, false)
                    ImGroupNavResult(
                        state = state.copy(
                            manage = false,
                            zone = ImGroupZone.LIST,
                            index = initialIndex(nextRows, false, activeSelectionForTab(state.tab)),
                        ),
                    )
                } else {
                    ImGroupNavResult(state = state, dismissed = true)
                }
            }

            ImGroupKey.CENTER -> when (state.zone) {
                ImGroupZone.HEADER -> {
                    val nextManage = !state.manage
                    val nextRows = rowsForTab(state.tab, nextManage)
                    ImGroupNavResult(
                        state = state.copy(
                            manage = nextManage,
                            zone = ImGroupZone.LIST,
                            index = initialIndex(nextRows, nextManage, activeSelectionForTab(state.tab)),
                        ),
                    )
                }

                ImGroupZone.TABS -> {
                    ImGroupNavResult(
                        state = state.copy(
                            zone = ImGroupZone.LIST,
                            index = initialIndex(rows, state.manage, activeSelectionForTab(state.tab)),
                        ),
                    )
                }

                ImGroupZone.LIST -> {
                    val row = rows.getOrNull(safeIndex)
                    if (row == null) {
                        ImGroupNavResult(state.copy(index = safeIndex))
                    } else {
                        when (row.action) {
                            ImGroupRowAction.Manage -> {
                                val nextRows = rowsForTab(state.tab, true)
                                ImGroupNavResult(
                                    state = state.copy(
                                        manage = true,
                                        zone = ImGroupZone.LIST,
                                        index = initialIndex(nextRows, true, activeSelectionForTab(state.tab)),
                                    ),
                                )
                            }

                            ImGroupRowAction.Done -> {
                                val nextRows = rowsForTab(state.tab, false)
                                ImGroupNavResult(
                                    state = state.copy(
                                        manage = false,
                                        zone = ImGroupZone.LIST,
                                        index = initialIndex(nextRows, false, activeSelectionForTab(state.tab)),
                                    ),
                                )
                            }

                            else -> ImGroupNavResult(
                                state = state.copy(index = safeIndex),
                                activate = row,
                            )
                        }
                    }
                }
            }

            ImGroupKey.UP -> when (state.zone) {
                ImGroupZone.HEADER -> ImGroupNavResult(state)
                ImGroupZone.TABS -> ImGroupNavResult(state.copy(zone = ImGroupZone.HEADER))
                ImGroupZone.LIST -> if (safeIndex > 0) {
                    ImGroupNavResult(state.copy(zone = ImGroupZone.LIST, index = safeIndex - 1))
                } else {
                    ImGroupNavResult(state.copy(zone = ImGroupZone.TABS))
                }
            }

            ImGroupKey.DOWN -> when (state.zone) {
                ImGroupZone.HEADER -> ImGroupNavResult(state.copy(zone = ImGroupZone.TABS))
                ImGroupZone.TABS -> ImGroupNavResult(
                    state.copy(
                        zone = ImGroupZone.LIST,
                        index = initialIndex(rows, state.manage, activeSelectionForTab(state.tab)),
                    ),
                )

                ImGroupZone.LIST -> if (safeIndex < rows.lastIndex) {
                    ImGroupNavResult(state.copy(index = safeIndex + 1))
                } else {
                    ImGroupNavResult(state.copy(index = safeIndex))
                }
            }

            ImGroupKey.LEFT -> when (state.zone) {
                ImGroupZone.HEADER -> ImGroupNavResult(
                    state.copy(
                        zone = ImGroupZone.LIST,
                        index = safeIndex,
                    ),
                )

                ImGroupZone.TABS -> {
                    val nextTab = ImGroupTab.next(state.tab, -1)
                    ImGroupNavResult(
                        state = state.copy(tab = nextTab, index = 0),
                        tabChanged = nextTab != state.tab,
                    )
                }

                ImGroupZone.LIST -> ImGroupNavResult(state.copy(index = safeIndex))
            }

            ImGroupKey.RIGHT -> when (state.zone) {
                ImGroupZone.HEADER -> ImGroupNavResult(state)
                ImGroupZone.TABS -> {
                    val nextTab = ImGroupTab.next(state.tab, 1)
                    ImGroupNavResult(
                        state = state.copy(tab = nextTab, index = 0),
                        tabChanged = nextTab != state.tab,
                    )
                }

                ImGroupZone.LIST -> ImGroupNavResult(
                    state.copy(
                        zone = ImGroupZone.HEADER,
                        index = safeIndex,
                    ),
                )
            }
        }
    }
}
