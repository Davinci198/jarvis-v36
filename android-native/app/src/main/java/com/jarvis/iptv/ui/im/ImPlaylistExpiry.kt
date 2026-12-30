package com.jarvis.iptv.ui.im

internal data class PlaylistExpiryState(
    val expired: Boolean,
    val daysLeft: Int,
)

private const val DAY_MS = 86_400_000L

internal fun playlistExpiryState(expiresAtMs: Long, nowMs: Long): PlaylistExpiryState {
    if (expiresAtMs <= nowMs) return PlaylistExpiryState(expired = true, daysLeft = 0)
    val diff = expiresAtMs - nowMs
    val days = ((diff + DAY_MS - 1L) / DAY_MS).toInt()
    return PlaylistExpiryState(expired = false, daysLeft = days)
}
