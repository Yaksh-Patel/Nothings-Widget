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
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.widget.SensorServiceController
import com.yaksh.nothingwidgets.widget.StepsWidgetProvider
import java.text.NumberFormat

object StepsWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = StepsWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_steps_name


    override val descriptionRes: Int = R.string.widget_steps_description

    override val settingsLayout: Int = R.layout.settings_steps

    /** A phone with no step counter can only ever show a dash. */
    override fun isAvailable(context: Context): Boolean =
        context.getSystemService(SensorManager::class.java)
            ?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    /** Nominal size of the drawn trail, per breakpoint. */
    private const val TRAIL_WIDTH_2X2_DP = 120
    private const val TRAIL_WIDTH_4X2_DP = 130
    private const val TRAIL_HEIGHT_DP = 62

    /**
     * How many steps advance the figure to the next pose.
     *
     * Deriving the pose from the count rather than from a timer is what makes the figure
     * still when you are: nothing pushes an update unless the sensor reports movement. The
     * service throttles those pushes to one per few seconds, and only while the screen is on.
     */
    private const val STEPS_PER_POSE = 2

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val snapshot = WidgetPrefs.currentSteps(context)
        val theme = WidgetThemes.resolve(context)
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
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_steps_1x1, value, goal, progress, snapshot.todaySteps, ready, trailWidthDp = 0, withGoal = false),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_steps_2x2, value, goal, progress, snapshot.todaySteps, ready, TRAIL_WIDTH_2X2_DP, withGoal = true),
                SizeF(250f, 110f) to build(context, theme, R.layout.widget_steps_4x2, value, goal, progress, snapshot.todaySteps, ready, TRAIL_WIDTH_4X2_DP, withGoal = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        value: String,
        goal: String,
        progress: Float,
        todaySteps: Int,
        ready: Boolean,
        /** 0 where the layout has no trail. */
        trailWidthDp: Int,
        withGoal: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetStepsRoot, theme)
        setTextViewText(R.id.stepsValue, value)
        setTextColor(R.id.stepsValue, theme.textPrimary)
        if (withGoal) {
            setTextViewText(R.id.stepsGoal, goal)
            setTextColor(R.id.stepsGoal, theme.textSecondary)
        }
        if (trailWidthDp > 0) {
            setImageViewBitmap(
                R.id.stepsTrail,
                WidgetArtFactory.pedometerBitmap(
                    widthDp = trailWidthDp,
                    heightDp = TRAIL_HEIGHT_DP,
                    progress = progress,
                    // Standing still until there is something real to report: with no
                    // sensor or no permission the figure holds the passing pose at the
                    // start of the trail rather than implying a walk that is not happening.
                    strideFrame = if (ready) todaySteps / STEPS_PER_POSE else 1,
                    density = context.resources.displayMetrics.density,
                    figureColor = if (ready) theme.textPrimary else theme.textDisabled,
                    trailColor = theme.accent,
                    trackColor = theme.track
                )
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
