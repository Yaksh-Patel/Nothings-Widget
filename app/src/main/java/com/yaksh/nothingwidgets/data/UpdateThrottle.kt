package com.yaksh.nothingwidgets.data

/**
 * At most one firing per [minIntervalMs], decided against a clock the caller passes in.
 *
 * No Android types, so the timing rules are unit-testable; callers pass
 * `SystemClock.elapsedRealtime()`. Leading-edge: the first call after a quiet spell fires at
 * once. Callers that must not lose the final value of a burst schedule a trailing call for
 * [delayUntilNext] and fire it with [markFired].
 *
 * Not thread-safe. Each owner touches its throttle from one thread.
 */
class UpdateThrottle(private val minIntervalMs: Long) {

    init {
        require(minIntervalMs >= 0) { "minIntervalMs must be non-negative" }
    }

    private var lastFiredAt: Long? = null

    /** Fires (and records the firing) if the window since the last one has passed. */
    fun shouldFire(nowMs: Long): Boolean {
        if (delayUntilNext(nowMs) > 0L) return false
        lastFiredAt = nowMs
        return true
    }

    /** Milliseconds until [shouldFire] would return true; 0 if it would now. */
    fun delayUntilNext(nowMs: Long): Long {
        val last = lastFiredAt ?: return 0L
        // A clock that went backwards (it should not, with elapsedRealtime) opens the window
        // rather than holding it shut for however far it jumped.
        if (nowMs < last) return 0L
        return (last + minIntervalMs - nowMs).coerceAtLeast(0L)
    }

    /** Records a firing that happened outside [shouldFire], e.g. a trailing call. */
    fun markFired(nowMs: Long) {
        lastFiredAt = nowMs
    }

    /** Forgets the last firing, so the next call fires at once. */
    fun reset() {
        lastFiredAt = null
    }
}
