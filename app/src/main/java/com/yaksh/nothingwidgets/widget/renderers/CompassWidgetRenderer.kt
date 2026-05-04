package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.CompassMath
import com.yaksh.nothingwidgets.widget.CompassWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.WidgetSizeResolver

object CompassWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = CompassWidgetProvider::class.java

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val size = WidgetSizeResolver.resolve(appWidgetManager, appWidgetId)
        val expanded = size.isAtLeast(2, 2)
        val snapshot = WidgetPrefs.currentCompass(context)
        val hasSensor = SensorServiceController.hasCompassSupport(context)

        // FIX (ux): Distinguish three compass states:
        //   1. No sensor hardware — show placeholder.
        //   2. Sensor exists but no reading yet (updatedAt == 0L) — show calibrating state
        //      with a visually distinct needle so the user knows to wave the phone.
        //   3. Normal — show live heading.
        val isCalibrating = hasSensor && snapshot.updatedAt == 0L
        val degrees = when {
            !hasSensor     -> 0
            isCalibrating  -> 0
            else           -> snapshot.degrees
        }
        val shortCardinal = when {
            !hasSensor    -> "N"
            isCalibrating -> "—"
            else          -> snapshot.cardinal
        }
        val longCardinal = if (!hasSensor || isCalibrating) {
            shortCardinal
        } else {
            CompassMath.longCardinal(shortCardinal)
        }

        val views = RemoteViews(
            context.packageName,
            if (expanded) R.layout.widget_compass_expanded else R.layout.widget_compass_compact
        ).apply {
            // Rotate the dial opposite the device heading so N stays pointed at true north.
            // The needle stays fixed and represents the top/head of the phone.
            setFloat(R.id.compassDial, "setRotation", -degrees.toFloat())
            setFloat(R.id.compassNeedle, "setRotation", 0f)
            setFloat(
                R.id.compassDial,
                "setAlpha",
                if (isCalibrating) 0.35f else 1.0f
            )
            setFloat(
                R.id.compassNeedle,
                "setAlpha",
                if (isCalibrating) 0.35f else 1.0f
            )

            if (expanded) {
                setTextViewText(
                    R.id.compassDegrees,
                    when {
                        !hasSensor    -> context.getString(R.string.widget_compass_placeholder)
                        isCalibrating -> context.getString(R.string.widget_compass_calibrating)
                        else          -> context.getString(R.string.widget_compass_degrees, degrees)
                    }
                )
                setTextViewText(
                    R.id.compassDirection,
                    when {
                        !hasSensor    -> context.getString(R.string.widget_compass_sensor_short)
                        isCalibrating -> context.getString(R.string.widget_compass_calibrating_short)
                        else          -> longCardinal
                    }
                )
            }

            setOnClickPendingIntent(R.id.widgetCompassRoot, openAppPendingIntent(context))
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            102,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
