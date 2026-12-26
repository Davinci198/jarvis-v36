package com.jarvis.iptv.ui.im

enum class ImHoldEvent { NONE, CONSUMED, TAP, LONG_PRESS }

/**
 * Tracks a held D-pad center key: a short press is reported as TAP on key-up,
 * while holding past [holdMs] reports LONG_PRESS once (on a repeat or on release).
 */
class ImCenterHold(private val holdMs: Long = DEFAULT_HOLD_MS) {
    private var downAtMs: Long? = null
    private var longFired = false

    fun onDown(nowMs: Long, repeatCount: Int): ImHoldEvent {
        if (repeatCount == 0) {
            downAtMs = nowMs
            longFired = false
            return ImHoldEvent.CONSUMED
        }
        val down = downAtMs ?: return ImHoldEvent.NONE
        if (!longFired && nowMs - down >= holdMs) {
            longFired = true
            return ImHoldEvent.LONG_PRESS
        }
        return ImHoldEvent.CONSUMED
    }

    fun onUp(nowMs: Long): ImHoldEvent {
        val down = downAtMs ?: return ImHoldEvent.NONE
        val fired = longFired
        reset()
        return when {
            fired -> ImHoldEvent.CONSUMED
            nowMs - down >= holdMs -> ImHoldEvent.LONG_PRESS
            else -> ImHoldEvent.TAP
        }
    }

    fun reset() {
        downAtMs = null
        longFired = false
    }

    companion object {
        const val DEFAULT_HOLD_MS = 550L
    }
}
