package com.yaksh.nothingwidgets.util

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

data class ScreenTimeSnapshot(
    val foregroundMillis: Long,
    val budgetMillis: Long
) {
    /** Fraction of the budget consumed. Can exceed 1; the ring clamps, the label does not. */
    val usedFraction: Float
        get() = if (budgetMillis > 0L) foregroundMillis.toFloat() / budgetMillis else 0f

    val isOverBudget: Boolean get() = budgetMillis > 0L && foregroundMillis >= budgetMillis
}

/**
 * Total foreground time today, via [UsageStatsManager].
 *
 * **The permission is unlike every other one in this app.** `PACKAGE_USAGE_STATS` is a
 * *special access* appop, not a runtime permission: there is no dialog, `requestPermissions`
 * does nothing, and `checkSelfPermission` reports denied even once the user has granted it.
 * The only correct check is an appop query, and the only way to grant it is to send the
 * user to `Settings.ACTION_USAGE_ACCESS_SETTINGS` and have them find this app in a list.
 *
 * The appop call is [AppOpsManager.checkOpNoThrow]. These two have swapped places over
 * time: `checkOpNoThrow` was deprecated in API 29 in favour of `unsafeCheckOpNoThrow`, and
 * compiling against API 36 deprecates `unsafeCheckOpNoThrow` right back in favour of
 * `checkOpNoThrow`. The latter has been public since API 19, so it is safe at minSdk 31
 * regardless of which one the platform currently prefers.
 *
 * `MODE_DEFAULT` is a genuine third state — "not decided" — where the platform says to fall
 * back to the manifest permission, which an ordinary app will never hold. It is treated as
 * denied here.
 */
object ScreenTimeReader {

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = try {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } catch (_: SecurityException) {
            return false
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Foreground milliseconds across all packages since local midnight, or null if usage
     * access has not been granted.
     *
     * Uses `queryAndAggregateUsageStats`, which sums a range rather than returning raw
     * daily buckets — those can start before midnight and would inflate the total. Summing
     * per-package foreground time is the same approximation Digital Wellbeing makes; it
     * can over-count slightly where the platform reports brief overlaps.
     */
    fun foregroundMillisToday(context: Context): Long? {
        if (!hasUsageAccess(context)) return null

        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val startOfDay = LocalDate.now()
            .atStartOfDay(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val now = System.currentTimeMillis()
        if (now <= startOfDay) return 0L

        return try {
            manager.queryAndAggregateUsageStats(startOfDay, now)
                .values
                .sumOf { it.totalTimeInForeground.coerceAtLeast(0L) }
        } catch (_: Exception) {
            // OEM builds have thrown here; a missing number is better than a crash.
            null
        }
    }
}
