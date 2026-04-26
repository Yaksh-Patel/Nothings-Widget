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
        val degrees = if (hasSensor) snapshot.degrees else 0
        val shortCardinal = if (hasSensor && snapshot.updatedAt != 0L) {
            snapshot.cardinal
        } else {
            "N"
        }
        val longCardinal = CompassMath.longCardinal(shortCardinal)

        val views = RemoteViews(
            context.packageName,
            if (expanded) R.layout.widget_compass_expanded else R.layout.widget_compass_compact
        ).apply {
            setFloat(R.id.compassNeedle, "setRotation", degrees.toFloat())

            if (expanded) {
                setTextViewText(
                    R.id.compassDegrees,
                    if (hasSensor) {
                        context.getString(R.string.widget_compass_degrees, degrees)
                    } else {
                        context.getString(R.string.widget_compass_placeholder)
                    }
                )
                setTextViewText(
                    R.id.compassDirection,
                    if (hasSensor) longCardinal else context.getString(R.string.widget_compass_sensor_short)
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
