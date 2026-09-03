package com.yaksh.nothingwidgets.util

import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import java.util.Calendar

data class DataUsageSnapshot(
    val mobileBytes: Long,
    val wifiBytes: Long,
    val capBytes: Long
) {
    val totalBytes: Long get() = mobileBytes + wifiBytes

    /** Mobile against the cap. Wi-Fi is not metered, so it is reported but not counted. */
    val usedFraction: Float
        get() = if (capBytes > 0L) mobileBytes.toFloat() / capBytes else 0f

    val isOverCap: Boolean get() = capBytes > 0L && mobileBytes >= capBytes
}

/**
 * Mobile and Wi-Fi bytes for the current calendar month.
 *
 * Shares the `PACKAGE_USAGE_STATS` grant with the screen time widget — the same special
 * access covers both, so a user who has granted one gets the other for free. That was the
 * reason to build these near each other.
 *
 * The cycle is the calendar month rather than a billing cycle. A real billing cycle needs
 * the day-of-month from the carrier, which is not readable without carrier privileges, so
 * "since the 1st" is honest where "since your bill date" would be a guess.
 */
object DataUsageReader {

    fun hasAccess(context: Context): Boolean = ScreenTimeReader.hasUsageAccess(context)

    fun snapshot(context: Context, capBytes: Long): DataUsageSnapshot? {
        if (!hasAccess(context)) return null

        val manager = context.getSystemService(NetworkStatsManager::class.java) ?: return null
        val start = startOfMonth()
        val now = System.currentTimeMillis()

        // TYPE_MOBILE and TYPE_WIFI are deprecated on ConnectivityManager for their old
        // getNetworkInfo uses, but querySummaryForDevice still documents its networkType
        // parameter as exactly these constants and there is no public alternative — the
        // NetworkTemplate overload is a system API. Suppressed here rather than app-wide.
        @Suppress("DEPRECATION")
        val mobile = bytesFor(manager, ConnectivityManager.TYPE_MOBILE, start, now)
        @Suppress("DEPRECATION")
        val wifi = bytesFor(manager, ConnectivityManager.TYPE_WIFI, start, now)
        if (mobile == null && wifi == null) return null

        return DataUsageSnapshot(
            mobileBytes = mobile ?: 0L,
            wifiBytes = wifi ?: 0L,
            capBytes = capBytes
        )
    }

    /**
     * @return null when the platform refuses this network type — a device with no SIM
     * throws rather than reporting zero, and zero would be a different claim.
     */
    private fun bytesFor(
        manager: NetworkStatsManager,
        networkType: Int,
        start: Long,
        end: Long
    ): Long? = try {
        // A null subscriber id means "all subscribers" and, since API 29, needs no
        // READ_PHONE_STATE.
        manager.querySummaryForDevice(networkType, null, start, end)
            ?.let { it.rxBytes + it.txBytes }
    } catch (_: SecurityException) {
        null
    } catch (_: Exception) {
        // RemoteException and assorted OEM failures.
        null
    }

    private fun startOfMonth(): Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}
