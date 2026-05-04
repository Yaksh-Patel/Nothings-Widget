package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.util.TypedValue
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.WidgetSizeResolver
import java.text.NumberFormat

object StepsWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = StepsWidgetProvider::class.java

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val size = WidgetSizeResolver.resolve(appWidgetManager, appWidgetId)
        val snapshot = WidgetPrefs.currentSteps(context)
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val hasSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        val hasPermission = SensorServiceController.isActivityRecognitionGranted(context)
        val ready = hasSensor && hasPermission
        val progress = if (ready && snapshot.goalSteps > 0) {
            snapshot.todaySteps.toFloat() / snapshot.goalSteps.toFloat()
        } else {
            0f
        }
        val bigSizeSp = when {
            size.widthCells >= 4 -> 36f
            size.widthCells >= 3 -> 33f
            else -> 29f
        }

        val views = RemoteViews(context.packageName, R.layout.widget_steps_responsive).apply {
            setTextViewText(
                R.id.stepsValue,
                when {
                    !hasSensor -> context.getString(R.string.widget_steps_na)
                    !hasPermission -> context.getString(R.string.widget_steps_locked)
                    else -> NumberFormat.getIntegerInstance().format(snapshot.todaySteps)
                }
            )
            setTextViewText(
                R.id.stepsGoal,
                when {
                    !hasSensor -> context.getString(R.string.widget_steps_sensor_short)
                    !hasPermission -> context.getString(R.string.widget_steps_allow_short)
                    else -> context.getString(
                        R.string.widget_steps_goal_value,
                        NumberFormat.getIntegerInstance().format(snapshot.goalSteps)
                    )
                }
            )
            setTextViewTextSize(R.id.stepsValue, TypedValue.COMPLEX_UNIT_SP, bigSizeSp)
            setTextViewTextSize(
                R.id.stepsGoal,
                TypedValue.COMPLEX_UNIT_SP,
                if (size.widthCells >= 4) 14f else 13f
            )
            setImageViewBitmap(
                R.id.stepsProgressRing,
                WidgetArtFactory.createStepProgressBitmap(
                    context = context,
                    widthDp = size.minWidthDp,
                    heightDp = size.minHeightDp,
                    progress = progress,
                    enabled = ready
                )
            )
            setOnClickPendingIntent(R.id.widgetStepsRoot, openAppPendingIntent(context))
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        return PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_STEPS_HISTORY
                putExtra(MainActivity.EXTRA_OPEN_SECTION, MainActivity.SECTION_STEPS_HISTORY)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
