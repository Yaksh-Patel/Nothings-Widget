package com.yaksh.nothingwidgets.util

import android.app.NotificationManager
import android.content.Context

/**
 * The four interruption filters, named as the user would describe them.
 *
 * [ALL] is DND off; the other three are all "on" but differ in what still gets through,
 * which is a distinction the widget surfaces in words rather than inventing a colour for.
 */
enum class DndMode {
    ALL,
    PRIORITY,
    ALARMS_ONLY,
    TOTAL_SILENCE;

    val isOn: Boolean get() = this != ALL

    companion object {
        fun from(filter: Int): DndMode = when (filter) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> PRIORITY
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> ALARMS_ONLY
            NotificationManager.INTERRUPTION_FILTER_NONE -> TOTAL_SILENCE
            else -> ALL
        }
    }
}

data class DndSnapshot(
    val mode: DndMode,
    val hasPolicyAccess: Boolean,
    /** True when a change was refused, so the widget can show the truth rather than the ask. */
    val toggleFailed: Boolean = false
)

/**
 * Do Not Disturb, via [NotificationManager.setInterruptionFilter].
 *
 * Needs notification policy access — the same grant the ringer widget already asks for, so
 * anyone who set that up gets this for free. Unlike the ringer, reading the current state
 * needs no permission at all: `getCurrentInterruptionFilter` is open, only *changing* it
 * is gated. So the widget can always show the truth even when it cannot act on it.
 */
object DndController {

    fun snapshot(context: Context): DndSnapshot {
        val manager = context.getSystemService(NotificationManager::class.java)
        return DndSnapshot(
            mode = DndMode.from(manager.currentInterruptionFilter),
            hasPolicyAccess = manager.isNotificationPolicyAccessGranted
        )
    }

    /**
     * Flips DND on or off.
     *
     * Turning it on always uses PRIORITY — the mode Quick Settings uses, and the only one
     * that respects the exceptions the user has already configured. Alarms-only and total
     * silence are recognised when the system is already in them, but never chosen here:
     * silently escalating someone to "no alarms" from a home-screen tap would be hostile.
     */
    fun toggle(context: Context): DndSnapshot {
        val manager = context.getSystemService(NotificationManager::class.java)
        val current = snapshot(context)
        if (!current.hasPolicyAccess) return current.copy(toggleFailed = true)

        val target = if (current.mode.isOn) {
            NotificationManager.INTERRUPTION_FILTER_ALL
        } else {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }

        return try {
            manager.setInterruptionFilter(target)
            snapshot(context)
        } catch (_: SecurityException) {
            snapshot(context).copy(toggleFailed = true)
        }
    }
}
