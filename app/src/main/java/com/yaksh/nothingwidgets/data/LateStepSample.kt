package com.yaksh.nothingwidgets.data

/**
 * Folds in a step sample that belongs to a day the stored window has already rolled past.
 *
 * The sensor service holds the newest counter value in memory and writes it on a throttle,
 * and with batching a reading can also arrive minutes after it was taken. So a sample from
 * 23:59 can reach the store after the midnight rollover has already started a new window at
 * an older total. Treated as a fresh sample, its steps would be counted as the new day's.
 *
 * They belong to the closed day, which nothing displays any more, so the right move is to
 * slide the open window's base forward by the late delta: today's count is unchanged, and
 * the next real sample counts only the steps taken after the late one.
 */
object LateStepSample {

    /**
     * @return the window to store alongside [lateTotal] as the new total, or null to drop the
     *   sample: a counter below the stored total means a reboot happened in between, and
     *   [StepMath.reconcile] already handles that when the next live sample arrives.
     */
    fun fold(storedBase: Int, storedToday: Int, storedTotal: Int, lateTotal: Int): StepMath.Window? {
        if (lateTotal < storedTotal) return null
        return StepMath.Window(base = storedBase + (lateTotal - storedTotal), todaySteps = storedToday)
    }
}
