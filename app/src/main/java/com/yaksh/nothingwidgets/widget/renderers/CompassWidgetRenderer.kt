package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.CompassMath
import com.yaksh.nothingwidgets.widget.CompassWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController

object CompassWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = CompassWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_compass_name

    override fun isAvailable(context: Context): Boolean =
        SensorServiceController.hasCompassSupport(context)

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val snapshot = WidgetPrefs.currentCompass(context)
        val hasSensor = SensorServiceController.hasCompassSupport(context)

        // Three states: no hardware, hardware but no reading yet, live.
        val isCalibrating = hasSensor && snapshot.updatedAt == 0L
        val degrees = if (!hasSensor || isCalibrating) 0 else snapshot.degrees

        val degreesText = when {
            !hasSensor -> context.getString(R.string.widget_compass_placeholder)
            isCalibrating -> context.getString(R.string.widget_compass_calibrating)
            else -> context.getString(R.string.widget_compass_degrees, degrees)
        }
        val directionText = when {
            !hasSensor -> context.getString(R.string.widget_compass_sensor_short)
            isCalibrating -> context.getString(R.string.widget_compass_calibrating_short)
            else -> CompassMath.longCardinal(snapshot.cardinal)
        }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_compass_1x1, degrees, isCalibrating, degreesText, directionText, withText = false),
                SizeF(110f, 110f) to build(context, R.layout.widget_compass_2x2, degrees, isCalibrating, degreesText, directionText, withText = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        layoutId: Int,
        degrees: Int,
        isCalibrating: Boolean,
        degreesText: String,
        directionText: String,
        withText: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        // Negated: `degrees` is the device heading (0 = facing north), so to keep the red
        // arm pointing at true north the needle must rotate *against* the heading. The
        // previous code rotated by +degrees, which mirrored the needle about the N-S axis
        // and pointed it east when you faced west.
        setFloat(R.id.compassNeedle, "setRotation", -degrees.toFloat())
        setFloat(R.id.compassNeedle, "setAlpha", if (isCalibrating) 0.35f else 1.0f)

        if (withText) {
            setTextViewText(R.id.compassDegrees, degreesText)
            setTextViewText(R.id.compassDirection, directionText)
        }

        setOnClickPendingIntent(R.id.widgetCompassRoot, openAppPendingIntent(context))
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            102,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
