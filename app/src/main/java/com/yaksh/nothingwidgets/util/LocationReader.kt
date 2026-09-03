package com.yaksh.nothingwidgets.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import com.yaksh.nothingwidgets.data.WidgetPrefs

data class Coordinates(val latitude: Double, val longitude: Double)

/**
 * Coarse position for the weather lookup.
 *
 * Deliberately uses only [LocationManager.getLastKnownLocation] and never requests a fix.
 * Weather is accurate to tens of kilometres, so a cached position from whatever app asked
 * last is more than good enough, and asking for a fresh fix from a widget would spin up
 * the radios on someone else's schedule.
 *
 * Providers are tried coarse-first: the network provider is cheap and usually warm, GPS is
 * the fallback and often stale, which is fine here.
 *
 * **On background reads.** This app requests only foreground location, so the platform
 * hands back null whenever the process is in the background — which is exactly when a
 * widget refresh runs. Rather than ask for ACCESS_BACKGROUND_LOCATION, which is a heavy
 * permission for a temperature reading, every successful read is cached and background
 * refreshes fall back to that. The cache is refreshed whenever the app is opened.
 */
object LocationReader {

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * A position to fetch weather for: live if the platform will give us one, otherwise the
     * last one we managed to read. Callers on a background thread will normally get the
     * cached value.
     */
    fun bestAvailable(context: Context): Coordinates? {
        if (!hasPermission(context)) return null
        liveLocation(context)?.let { return it }
        return WidgetPrefs.cachedCoordinates(context)
            ?.let { (latitude, longitude) -> Coordinates(latitude, longitude) }
    }

    /**
     * Reads a live position and caches it. Only succeeds while the app counts as
     * foreground; call it from the activity to keep the cache warm.
     */
    fun refreshCache(context: Context): Coordinates? =
        liveLocation(context)?.also { WidgetPrefs.recordCoordinates(context, it.latitude, it.longitude) }

    private fun liveLocation(context: Context): Coordinates? {
        if (!hasPermission(context)) return null

        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.FUSED_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.GPS_PROVIDER,
        )

        var best: android.location.Location? = null
        for (provider in providers) {
            val location = try {
                if (!manager.isProviderEnabled(provider)) continue
                manager.getLastKnownLocation(provider)
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                // Provider not present on this device.
                null
            } ?: continue

            if (best == null || location.time > best.time) best = location
        }

        return best?.let { Coordinates(it.latitude, it.longitude) }
    }
}
