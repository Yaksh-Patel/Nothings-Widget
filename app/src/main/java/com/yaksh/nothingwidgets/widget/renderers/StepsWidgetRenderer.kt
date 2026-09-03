package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import java.text.NumberFormat

object StepsWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = StepsWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_steps_name

    /** A phone with no step counter can only ever show a dash. */
    override fun isAvailable(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)
            ?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Nominal side, in dp, of the dot ring drawn for each size bucket. */
    private const val RING_SIDE_DP = 120

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val snapshot = WidgetPrefs.currentSteps(context)
        val hasSensor = context.getSystemService(SensorManager::class.java)
            .getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        val hasPermission = SensorServiceController.isActivityRecognitionGranted(context)
        val ready = hasSensor && hasPermission

        val progress = if (ready && snapshot.goalSteps > 0) {
            snapshot.todaySteps.toFloat() / snapshot.goalSteps.toFloat()
        } else {
            0f
        }

        val formatter = NumberFormat.getIntegerInstance()
        val value = when {
            !hasSensor -> context.getString(R.string.widget_steps_na)
            !hasPermission -> context.getString(R.string.widget_steps_locked)
            else -> formatter.format(snapshot.todaySteps)
        }
        val goal = when {
            !hasSensor -> context.getString(R.string.widget_steps_sensor_short)
            !hasPermission -> context.getString(R.string.widget_steps_allow_short)
            else -> context.getString(
                R.string.widget_steps_goal_value,
                formatter.format(snapshot.goalSteps)
            )
        }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_steps_1x1, value, goal, progress, ready, withRing = false, withGoal = false),
                SizeF(110f, 110f) to build(context, R.layout.widget_steps_2x2, value, goal, progress, ready, withRing = true, withGoal = true),
                SizeF(250f, 110f) to build(context, R.layout.widget_steps_4x2, value, goal, progress, ready, withRing = true, withGoal = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        layoutId: Int,
        value: String,
        goal: String,
        progress: Float,
        ready: Boolean,
        withRing: Boolean,
        withGoal: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.stepsValue, value)
        if (withGoal) {
            setTextViewText(R.id.stepsGoal, goal)
        }
        if (withRing) {
            setImageViewBitmap(
                R.id.stepsProgressRing,
                WidgetArtFactory.dotRingBitmap(context, RING_SIDE_DP, progress, ready)
            )
        }
        setOnClickPendingIntent(R.id.widgetStepsRoot, openAppPendingIntent(context))
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
