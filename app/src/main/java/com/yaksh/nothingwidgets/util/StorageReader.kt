package com.yaksh.nothingwidgets.util

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager

data class StorageSnapshot(
    val freeBytes: Long,
    val totalBytes: Long
) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0L)

    /** Fraction of the volume still free, 0..1. The ring fills with what is left. */
    val freeFraction: Float
        get() = if (totalBytes > 0L) (freeBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

    /** Nearly full is the one state worth shouting about. */
    val isLow: Boolean get() = totalBytes > 0L && freeFraction <= LOW_THRESHOLD_FRACTION

    val isUsable: Boolean get() = totalBytes > 0L

    companion object {
        const val LOW_THRESHOLD_FRACTION = 0.10f
    }
}

/**
 * Reads internal storage size, with no permission of any kind.
 *
 * Prefers [StorageStatsManager], whose `getTotalBytes` reports the *advertised* capacity —
 * the 256 GB on the box — rather than the smaller formatted capacity of the data
 * partition. That is the number Settings shows, so the widget agrees with the rest of the
 * system. `getTotalBytes` and `getFreeBytes` on `UUID_DEFAULT` need no permission; only
 * the per-package query methods do.
 *
 * [StatFs] on the data directory is the fallback if that ever throws.
 */
object StorageReader {

    fun snapshot(context: Context): StorageSnapshot {
        readViaStorageStats(context)?.let { return it }
        return readViaStatFs()
    }

    private fun readViaStorageStats(context: Context): StorageSnapshot? = try {
        val stats = context.getSystemService(StorageStatsManager::class.java)
        val uuid = StorageManager.UUID_DEFAULT
        StorageSnapshot(
            freeBytes = stats.getFreeBytes(uuid),
            totalBytes = stats.getTotalBytes(uuid)
        )
    } catch (_: Exception) {
        // getFreeBytes/getTotalBytes declare IOException, and OEM builds have been known to
        // throw others. Storage numbers are not worth crashing a widget over.
        null
    }

    private fun readViaStatFs(): StorageSnapshot = try {
        val stat = StatFs(Environment.getDataDirectory().absolutePath)
        StorageSnapshot(
            freeBytes = stat.availableBytes,
            totalBytes = stat.totalBytes
        )
    } catch (_: Exception) {
        StorageSnapshot(freeBytes = 0L, totalBytes = 0L)
    }
}
