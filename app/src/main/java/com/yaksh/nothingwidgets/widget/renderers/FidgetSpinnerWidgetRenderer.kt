package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.widget.FidgetSpinnerWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver
import java.text.NumberFormat

object FidgetSpinnerWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = FidgetSpinnerWidgetProvider::class.java

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val snapshot = WidgetPrefs.currentFidget(context, appWidgetId)
        val views = RemoteViews(context.packageName, R.layout.widget_fidget_spinner).apply {
            setFloat(R.id.fidgetSpinnerRotor, "setRotation", snapshot.rotationDegrees.toFloat())
            setTextViewText(
                R.id.fidgetSpinCount,
                if (snapshot.spinCount == 0) {
                    context.getString(R.string.widget_fidget_tap)
                } else {
                    context.getString(
                        R.string.widget_fidget_spin_count,
                        NumberFormat.getIntegerInstance().format(snapshot.spinCount)
                    )
                }
            )

            val spinIntent = spinPendingIntent(context, appWidgetId)
            setOnClickPendingIntent(R.id.widgetFidgetRoot, spinIntent)
            setOnClickPendingIntent(R.id.fidgetSpinnerRotor, spinIntent)
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun spinPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            7000 + appWidgetId,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_SPIN_FIDGET
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
