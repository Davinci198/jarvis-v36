package com.jarvis.iptv.ui.player

enum class PlayerExitRoute { LIVE, MOVIES, SERIES }

enum class PlayerExitAction {
    STAY,
    HISTORY,
    LIVE,
    MOVIES,
    SERIES,
    EXIT,
}

object PlayerExitActions {
    const val COLUMNS = 2
    const val ROWS = 3

    val ordered: List<PlayerExitAction> = listOf(
        PlayerExitAction.STAY,
        PlayerExitAction.HISTORY,
        PlayerExitAction.LIVE,
        PlayerExitAction.MOVIES,
        PlayerExitAction.SERIES,
        PlayerExitAction.EXIT,
    )

    fun indexOf(action: PlayerExitAction): Int = ordered.indexOf(action)

    fun rowOf(index: Int): Int = index.coerceIn(0, ordered.lastIndex) / COLUMNS

    fun columnOf(index: Int): Int = index.coerceIn(0, ordered.lastIndex) % COLUMNS

    fun moveHorizontal(index: Int, delta: Int): Int {
        val safe = index.coerceIn(0, ordered.lastIndex)
        val row = rowOf(safe)
        val column = (columnOf(safe) + delta).mod(COLUMNS)
        return row * COLUMNS + column
    }

    fun moveVertical(index: Int, delta: Int): Int {
        val safe = index.coerceIn(0, ordered.lastIndex)
        val row = (rowOf(safe) + delta).coerceIn(0, ROWS - 1)
        return row * COLUMNS + columnOf(safe)
    }
}
