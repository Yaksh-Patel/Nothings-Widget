package com.yaksh.nothingwidgets.util

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.util.concurrent.TimeUnit

data class CalendarEvent(
    val eventId: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean,
    val location: String?
) {
    fun isInProgress(now: Long = System.currentTimeMillis()): Boolean =
        now in beginMillis until endMillis

    fun millisUntilStart(now: Long = System.currentTimeMillis()): Long = beginMillis - now
}

/**
 * The next event worth showing, from the system calendar provider.
 *
 * Queries `Instances` rather than `Events`, which is the difference between "the next
 * thing on your calendar" and "the next row in a table": only Instances expands recurrence
 * rules, so a weekly standup shows up on the right day rather than on the day it was first
 * created.
 */
object CalendarReader {

    /** A week is far enough that "nothing scheduled" means it, without scanning a year. */
    private val LOOKAHEAD_MILLIS = TimeUnit.DAYS.toMillis(7)

    private val PROJECTION = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.EVENT_LOCATION,
    )

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * The event happening now, or the next one starting within a week. Null when the
     * calendar is empty over that window; null also when permission is missing, which the
     * caller distinguishes with [hasPermission].
     *
     * Declined and cancelled events are filtered out — showing someone a meeting they said
     * no to is worse than showing nothing.
     */
    fun nextEvent(context: Context): CalendarEvent? {
        if (!hasPermission(context)) return null

        val now = System.currentTimeMillis()
        // Start the window slightly in the past so an event already under way is still
        // found rather than skipped in favour of the one after it.
        val windowStart = now - TimeUnit.HOURS.toMillis(12)
        val windowEnd = now + LOOKAHEAD_MILLIS

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, windowStart)
            ContentUris.appendId(this, windowEnd)
        }.build()

        val selection = "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ? " +
            "AND ${CalendarContract.Instances.STATUS} IS NOT ?"
        val selectionArgs = arrayOf(
            CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED.toString(),
            CalendarContract.Instances.STATUS_CANCELED.toString()
        )

        return try {
            context.contentResolver.query(
                uri,
                PROJECTION,
                selection,
                selectionArgs,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val begin = cursor.getLong(2)
                    val end = cursor.getLong(3)
                    // Skip anything already finished; the 12-hour lookbehind exists only to
                    // catch events still running.
                    if (end <= now) continue

                    return@use CalendarEvent(
                        eventId = cursor.getLong(0),
                        title = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: "",
                        beginMillis = begin,
                        endMillis = end,
                        isAllDay = cursor.getInt(4) == 1,
                        location = cursor.getString(5)?.takeIf { it.isNotBlank() }
                    )
                }
                null
            }
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            // Provider absent or an OEM cursor quirk; no event is better than a crash.
            null
        }
    }
}
