package com.yaksh.nothingwidgets.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.text.format.DateUtils
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.AudioController
import com.yaksh.nothingwidgets.util.CompassMath
import java.text.NumberFormat

object WidgetRenderCoordinator {

    fun updateAll(context: Context) {
        updateRingerWidgets(context)
        updateStepsWidgets(context)
        updateCompassWidgets(context)
    }

    fun updateRingerWidgets(context: Context) {
        val widgetIds = WidgetPresence.ringerIds(context)
        if (widgetIds.isEmpty()) {
            return
        }

        val state = AudioController.snapshot(context)
        val views = RemoteViews(context.packageName, R.layout.widget_ringer).apply {
            setTextViewText(
                R.id.ringerMode,
                if (state.isVibrate) context.getString(R.string.vibrate_label) else context.getString(
                    R.string.ring_label
                )
            )
            setTextViewText(
                R.id.ringerCaption,
                if (state.isVibrate) {
                    context.getString(R.string.widget_ringer_vibrate_caption)
                } else {
                    context.getString(R.string.widget_ringer_ring_caption, state.volume)
                }
            )
            setImageViewResource(
                R.id.ringerIcon,
                if (state.isVibrate) {
                    android.R.drawable.ic_lock_silent_mode
                } else {
                    android.R.drawable.ic_lock_silent_mode_off
                }
            )
            setInt(
                R.id.ringerButton,
                "setBackgroundResource",
                if (state.isVibrate) {
                    R.drawable.bg_widget_circle_alert
                } else {
                    R.drawable.bg_widget_circle
                }
            )
            setOnClickPendingIntent(R.id.ringerButton, toggleRingerPendingIntent(context))
            setOnClickPendingIntent(R.id.widgetRingerRoot, openAppPendingIntent(context))
        }

        AppWidgetManager.getInstance(context).updateAppWidget(widgetIds, views)
    }

    fun updateStepsWidgets(context: Context) {
        val widgetIds = WidgetPresence.stepsIds(context)
        if (widgetIds.isEmpty()) {
            return
        }

        val sensorManager = context.getSystemService(SensorManager::class.java)
        val hasSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        val hasPermission = SensorServiceController.isActivityRecognitionGranted(context)
        val snapshot = WidgetPrefs.currentSteps(context)
        val views = RemoteViews(context.packageName, R.layout.widget_steps).apply {
            setTextViewText(
                R.id.stepsValue,
                when {
                    !hasSensor -> "--"
                    !hasPermission -> "LOCK"
                    else -> NumberFormat.getIntegerInstance().format(snapshot.todaySteps)
                }
            )
            setTextViewText(
                R.id.stepsCaption,
                when {
                    !hasSensor -> context.getString(R.string.widget_steps_missing_sensor)
                    !hasPermission -> context.getString(R.string.widget_steps_needs_permission)
                    snapshot.updatedAt == 0L -> context.getString(R.string.widget_steps_waiting)
                    else -> context.getString(
                        R.string.widget_steps_updated,
                        DateUtils.getRelativeTimeSpanString(
                            snapshot.updatedAt,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS
                        )
                    )
                }
            )
            setOnClickPendingIntent(R.id.widgetStepsRoot, openAppPendingIntent(context))
        }

        AppWidgetManager.getInstance(context).updateAppWidget(widgetIds, views)
    }

    fun updateCompassWidgets(context: Context) {
        val widgetIds = WidgetPresence.compassIds(context)
        if (widgetIds.isEmpty()) {
            return
        }

        val snapshot = WidgetPrefs.currentCompass(context)
        val hasSensor = SensorServiceController.hasCompassSupport(context)
        val shortCardinal = if (snapshot.updatedAt == 0L) "N" else snapshot.cardinal
        val longCardinal = CompassMath.longCardinal(shortCardinal)
        val views = RemoteViews(context.packageName, R.layout.widget_compass).apply {
            setTextViewText(
                R.id.compassDegrees,
                if (hasSensor) {
                    context.getString(R.string.widget_compass_degrees, snapshot.degrees)
                } else {
                    context.getString(R.string.widget_compass_placeholder)
                }
            )
            setTextViewText(
                R.id.compassDirection,
                if (hasSensor) longCardinal else context.getString(R.string.widget_compass_missing_sensor)
            )
            setTextViewText(
                R.id.compassBadge,
                if (hasSensor) shortCardinal else "?"
            )
            setTextViewText(
                R.id.compassCaption,
                when {
                    !hasSensor -> context.getString(R.string.widget_compass_missing_sensor)
                    snapshot.updatedAt == 0L -> context.getString(R.string.widget_compass_waiting)
                    else -> context.getString(R.string.widget_compass_live)
                }
            )
            setFloat(R.id.compassNeedle, "setRotation", snapshot.degrees.toFloat())
            setOnClickPendingIntent(R.id.widgetCompassRoot, openAppPendingIntent(context))
        }

        AppWidgetManager.getInstance(context).updateAppWidget(widgetIds, views)
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun toggleRingerPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            200,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_TOGGLE_RINGER
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
