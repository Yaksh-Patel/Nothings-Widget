package com.yaksh.nothingwidgets.data

import kotlin.math.roundToInt

/**
 * The arithmetic behind "steps today", with no Android types so it can be unit-tested.
 *
 * `TYPE_STEP_COUNTER` reports a running total since the last boot, never a daily count, so
 * today's figure is always `total - base` for some base. Everything that goes wrong with a
 * pedometer widget goes wrong in how that base moves, which is why it lives here and only
 * here:
 *
 * - **A new calendar day** starts the window at the last total we saw, so today begins at
 *   zero. The steps between that reading and the next are split across midnight by
 *   [todayShare], because with nothing resident the next reading can come hours later.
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
     * @param todayShare the fraction of the steps since the stored reading that belong to
     *   [today]; see [todayShare]. The rest belong to a closed day nothing displays, so they
     *   are simply not counted.
     */
    fun reconcile(
        storedDay: String?,
        today: String,
        storedBase: Int,
        storedToday: Int,
        storedTotal: Int,
        newTotal: Int,
        todayShare: Double = 1.0
    ): Window {
        // First reading ever: nothing to compare it with, so today starts here.
        if (storedDay == null) return Window(base = newTotal, todaySteps = 0)

        val window = rollover(storedDay, today, storedBase, storedToday, storedTotal)

        // The counter went backwards: a reboot, so every step since boot is new. The ones
        // already counted in this window are kept either way.
        val delta = if (newTotal < storedTotal) newTotal else newTotal - storedTotal
        val todaySteps = window.todaySteps + (delta * todayShare.coerceIn(0.0, 1.0)).roundToInt()
        return Window(base = newTotal - todaySteps, todaySteps = todaySteps)
    }

    /**
     * How much of the walking between two readings belongs to today, when a midnight fell
     * between them.
     *
     * Nothing is resident to count steps as they happen, so all there is to go on is the
     * previous reading's time and the newest event's timestamp, which for the step counter
     * is when the last step it counts was taken. That gives two firm answers and one
     * estimate:
     *
     * - The previous reading is from today: no boundary in between, all of it is today's.
     * - The last step came before today started: none of it is today's.
     * - Otherwise the steps fell somewhere between the previous reading and the last step,
     *   and they are split in proportion to how much of that span lies after midnight. It
     *   assumes an even pace, which a walk rarely is, but readings come every minute while
     *   the screen is on, so the span that needs guessing is usually short.
     *
     * With no previous reading time on record (state from before readings were timed), all
     * of it is today's, which is what the counter always did.
     *
     * @param dayStart when today began, in the same wall-clock millis as the other two.
     */
    fun todayShare(previousReadingAt: Long, lastStepAt: Long, dayStart: Long): Double = when {
        previousReadingAt >= dayStart -> 1.0
        lastStepAt <= dayStart -> 0.0
        previousReadingAt <= 0L -> 1.0
        else -> (lastStepAt - dayStart).toDouble() / (lastStepAt - previousReadingAt)
    }
}
