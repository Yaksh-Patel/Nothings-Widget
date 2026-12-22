package com.yaksh.nothingwidgets.widget

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.yaksh.nothingwidgets.data.ThemeFingerprint
import com.yaksh.nothingwidgets.data.WidgetThemes

/**
 * Repaints every widget when the resolved palette has changed since the last full repaint.
 *
 * Colours are baked at render time, many of them into bitmap pixels, so a resource-based
 * theme cannot follow a dark-mode toggle or a new wallpaper on its own. Instead the
 * resolved global theme is fingerprinted ([ThemeFingerprint]) and compared at cheap,
 * already-running moments: the minute tick, a provider's `onUpdate`, and the sensor
 * service's configuration and wallpaper-colour callbacks. A check costs a handful of
 * `getColor` calls and one in-memory prefs read; a repaint happens only on a real change,
 * so a fixed dark or light theme never repaints on a night toggle.
 *
 * The digest lives in its own prefs file so it never contends with, or is wiped alongside,
 * user settings.
 */
object ThemeWatch {

    private const val TAG = "ThemeWatch"
    private const val PREFS = "theme_watch"
    private const val KEY_FINGERPRINT = "fingerprint"

    /** Called from the main thread and the service's HandlerThread. */
    private val lock = Any()

    /**
     * Repaints all widgets if the palette changed, and returns whether it did — callers
     * that were about to redraw a subset can skip it.
     *
     * Compare-and-store happens under the lock, so two concurrent checks of one change
     * repaint once. The repaint itself runs outside it, so a slow render never blocks the
     * other thread's check.
     */
    fun repaintIfChanged(context: Context): Boolean {
        val changed = synchronized(lock) {
            val current = current(context)
            val prefs = prefs(context)
            if (prefs.contains(KEY_FINGERPRINT) && prefs.getLong(KEY_FINGERPRINT, 0L) == current) {
                false
            } else {
                prefs.edit().putLong(KEY_FINGERPRINT, current).apply()
                true
            }
        }
        if (changed) {
            Log.i(TAG, "theme changed, repainting all")
            WidgetRenderCoordinator.updateAll(context)
        }
        return changed
    }

    /**
     * Stores the current fingerprint without repainting. [WidgetRenderCoordinator.updateAll]
     * calls this, so any full repaint — a settings change, a refresh — leaves the stored
     * value current and the next check does not repaint a second time.
     */
    fun record(context: Context) {
        synchronized(lock) {
            prefs(context).edit().putLong(KEY_FINGERPRINT, current(context)).apply()
        }
    }

    /**
     * The global theme, without the clock's opacity override: that override is a user
     * setting, and changing a setting already repaints.
     */
    private fun current(context: Context): Long =
        ThemeFingerprint.of(WidgetThemes.resolve(context))

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
