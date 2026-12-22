package com.yaksh.nothingwidgets.data

/**
 * The arithmetic behind "steps today", with no Android types so it can be unit-tested.
 *
 * `TYPE_STEP_COUNTER` reports a running total since the last boot, never a daily count, so
 * today's figure is always `total - base` for some base. Everything that goes wrong with a
 * pedometer widget goes wrong in how that base moves, which is why it lives here and only
 * here:
 *
 * - **A new calendar day** starts the window at the last total we saw, so today begins at
 *   zero and any steps between that sample and the next are counted as today's. With the
 *   service running, that gap is a handful of steps either side of midnight.
 * - **A reboot** resets the hardware counter to near zero. The old code re-baselined at the
 *   new total, which threw away every step already taken today. Here the steps already
 *   counted are carried: the base goes to `newTotal - (storedToday + newTotal)`, i.e.
 *   `-storedToday`. A negative base is deliberate — it is exactly the offset that keeps
 *   `total - base` equal to the pre-reboot count plus the steps since boot.
 * - **Anything else** — a timezone change, a package replace, a second broadcast for a day
 *   already rolled — changes nothing. A rollover is keyed on the day actually differing,
 *   never on the broadcast that asked for it.
 *
 * A reset is recognised by the counter going *backwards* against the last stored total,
 * not against the base: after a carried reboot the base is negative, so comparing with it
 * would never see the next one.
 */
object StepMath {

    /** What to persist: the base for today's window, and the count it yields. */
    data class Window(val base: Int, val todaySteps: Int)

    /**
     * Whether the stored window belongs to a day other than [today]. A null stored day means
     * no sample has ever been taken, so there is nothing to roll.
     */
    fun needsRollover(storedDay: String?, today: String): Boolean =
        storedDay != null && storedDay != today

    /**
     * The window after a day change with no new sample. Idempotent: it reads only the
     * stored total, which a rollover never writes, so two racing callers agree.
     */
    fun rollover(
        storedDay: String?,
        today: String,
        storedBase: Int,
        storedToday: Int,
        storedTotal: Int
    ): Window =
        if (needsRollover(storedDay, today)) Window(base = storedTotal, todaySteps = 0)
        else Window(base = storedBase, todaySteps = storedToday)

    /**
     * Folds a new hardware reading into the stored window.
     *
     * @param storedDay the day the stored window belongs to, or null if there has never been
     *   a sample (the caller also passes null when no total was ever stored, since a base
     *   without a total is meaningless).
     * @param newTotal the counter's value now.
     */
    fun reconcile(
        storedDay: String?,
        today: String,
        storedBase: Int,
        storedToday: Int,
        storedTotal: Int,
        newTotal: Int
    ): Window {
        // First reading ever: nothing to compare it with, so today starts here.
        if (storedDay == null) return Window(base = newTotal, todaySteps = 0)

        val window = rollover(storedDay, today, storedBase, storedToday, storedTotal)

        if (newTotal < storedTotal) {
            // The counter went backwards: a reboot. Every step since boot is new, and the
            // ones already counted in this window are kept.
            val todaySteps = window.todaySteps + newTotal
            return Window(base = newTotal - todaySteps, todaySteps = todaySteps)
        }

        return Window(
            base = window.base,
            todaySteps = (newTotal - window.base).coerceAtLeast(0)
        )
    }
}
