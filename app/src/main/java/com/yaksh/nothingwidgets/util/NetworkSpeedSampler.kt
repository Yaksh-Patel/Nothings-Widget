package com.yaksh.nothingwidgets.util

import android.net.TrafficStats
import android.os.SystemClock

data class NetworkSpeed(val downBytesPerSecond: Long, val upBytesPerSecond: Long) {
    val isIdle: Boolean get() = downBytesPerSecond < IDLE_FLOOR && upBytesPerSecond < IDLE_FLOOR

    companion object {
        /**
         * Below this, background chatter reads as a number when it should read as nothing.
         * Decimal, matching the KB/MB the renderer formats in — a binary floor here would
         * leave a band where the value rounded to "1 KB" under an "IDLE" label.
         */
        const val IDLE_FLOOR = 1_000L
        val ZERO = NetworkSpeed(0L, 0L)
    }
}

/**
 * Turns [TrafficStats]' cumulative byte counters into a rate.
 *
 * `TrafficStats` reports totals since boot, not a speed, so a rate only exists between two
 * samples — which is the entire reason the speed widget needs something running and the
 * other widgets do not. One sample tells you nothing.
 *
 * No permission required. Stateful and not thread-safe; the sensor service owns exactly one.
 */
class NetworkSpeedSampler {

    private var lastRxBytes = 0L
    private var lastTxBytes = 0L
    private var lastSampleAt = 0L

    /** Drops any accumulated baseline, so the next sample starts a fresh interval. */
    fun reset() {
        lastSampleAt = 0L
    }

    /**
     * @return the rate since the previous call, or null if this is the first sample, the
     * interval was too short to divide by, or the counters are unavailable on this device.
     */
    fun sample(): NetworkSpeed? {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            return null
        }

        val now = SystemClock.elapsedRealtime()
        val previousAt = lastSampleAt
        lastSampleAt = now

        val elapsed = now - previousAt
        val previousRx = lastRxBytes
        val previousTx = lastTxBytes
        lastRxBytes = rx
        lastTxBytes = tx

        // First sample establishes the baseline and nothing else.
        if (previousAt == 0L || elapsed < MIN_INTERVAL_MS) return null

        // Counters reset on reboot; a negative delta means that happened, not a negative rate.
        val downDelta = (rx - previousRx).coerceAtLeast(0L)
        val upDelta = (tx - previousTx).coerceAtLeast(0L)

        return NetworkSpeed(
            downBytesPerSecond = downDelta * 1000L / elapsed,
            upBytesPerSecond = upDelta * 1000L / elapsed
        )
    }

    private companion object {
        const val MIN_INTERVAL_MS = 250L
    }
}
