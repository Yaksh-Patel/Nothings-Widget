package com.yaksh.nothingwidgets.util

import android.net.TrafficStats
import android.os.SystemClock

data class NetworkSpeed(
    val downBytesPerSecond: Long,
    val upBytesPerSecond: Long,
    /** Bytes received since boot, straight from the counters. */
    val totalRxBytes: Long = 0L,
    /** Bytes sent since boot. */
    val totalTxBytes: Long = 0L
) {
    val isIdle: Boolean get() = downBytesPerSecond < IDLE_FLOOR && upBytesPerSecond < IDLE_FLOOR

    /**
     * What the widget would actually draw, collapsed to a comparable key.
     *
     * The widget used to push an update whenever the raw byte count differed, which is
     * essentially every sample — background chatter alone moves it — so it repainted once a
     * second whether or not anything visible changed. That was the lag. Comparing at the
     * resolution the renderer displays means a push only happens when a digit moves.
     */
    val displayKey: String
        get() = "${rateBucket(downBytesPerSecond)}:${rateBucket(upBytesPerSecond)}:" +
            "${totalBucket(totalRxBytes)}:${totalBucket(totalTxBytes)}"

    private fun rateBucket(bytesPerSecond: Long): Long = when {
        bytesPerSecond < IDLE_FLOOR -> 0L
        bytesPerSecond < 1_000_000L -> bytesPerSecond / 1_000L        // whole KB
        bytesPerSecond < 10_000_000L -> bytesPerSecond / 100_000L     // tenths of a MB
        else -> bytesPerSecond / 1_000_000L                           // whole MB
    }

    /** Totals are drawn coarsely, so they need to move a lot to be worth a repaint. */
    private fun totalBucket(bytes: Long): Long = when {
        bytes < 1_000_000L -> bytes / 100_000L
        bytes < 1_000_000_000L -> bytes / 1_000_000L
        else -> bytes / 100_000_000L
    }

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
 * The totals it carries alongside the rate are those same since-boot counters, passed
 * through unchanged: they are what the platform actually knows, and accumulating our own
 * would only be a worse copy that resets whenever the service does.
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
     * @return the rate since the previous call plus the running totals, or null if this is
     * the first sample, the interval was too short to divide by, or the counters are
     * unavailable on this device.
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
            upBytesPerSecond = upDelta * 1000L / elapsed,
            totalRxBytes = rx,
            totalTxBytes = tx
        )
    }

    private companion object {
        const val MIN_INTERVAL_MS = 250L
    }
}
