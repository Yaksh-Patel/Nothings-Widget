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
import com.yaksh.nothingwidgets.data.WeatherSnapshot
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.LocationReader
import com.yaksh.nothingwidgets.util.WeatherCondition
import com.yaksh.nothingwidgets.widget.WeatherWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver
import kotlin.math.roundToInt

/**
 * The first widget whose data lives off the device, and so the first with failure states
 * that persist rather than resolve themselves.
 *
 * Rendering never touches the network: it draws whatever the cache holds and says how old
 * that is. Four states, in priority order:
 *
 *  1. **No permission** — location was never granted. Tapping opens the app to grant it.
 *  2. **No reading yet** — granted, but nothing fetched (no cached fix, or first run).
 *  3. **Stale** — a reading exists but is hours old. Shown, and labelled as old, because a
 *     three-hour-old temperature is still more useful than a dash.
 *  4. **Live**.
 *
 * The distinction matters: a widget that shows "--" for all four is unfixable by the user,
 * because it never says which thing is wrong.
 */
object WeatherWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = WeatherWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_weather_name

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val granted = LocationReader.hasPermission(context)
        val snapshot = WidgetPrefs.currentWeather(context)
        val condition = WeatherCondition.fromWmoCode(snapshot.wmoCode)

        val temperature = when {
            !granted -> context.getString(R.string.widget_weather_no_permission_short)
            !snapshot.hasReading -> context.getString(R.string.widget_weather_placeholder)
            else -> formatDegrees(context, snapshot.temperature, snapshot.isFahrenheit)
        }
        val conditionText = context.getString(
            when {
                !granted -> R.string.widget_weather_no_permission
                !snapshot.hasReading -> R.string.widget_weather_waiting
                else -> condition.labelRes
            }
        )
        val range = if (snapshot.hasReading && granted) {
            context.getString(
                R.string.widget_weather_range,
                formatDegrees(context, snapshot.high, snapshot.isFahrenheit),
                formatDegrees(context, snapshot.low, snapshot.isFahrenheit)
            )
        } else {
            null
        }
        val freshness = freshnessLabel(context, granted, snapshot)

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_weather_1x1, granted, snapshot, condition, temperature, conditionText, range, freshness, Slots.TEMP),
                SizeF(110f, 40f) to build(context, R.layout.widget_weather_2x1, granted, snapshot, condition, temperature, conditionText, range, freshness, Slots.TEMP_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_weather_2x2, granted, snapshot, condition, temperature, conditionText, range, freshness, Slots.FULL),
                SizeF(250f, 110f) to build(context, R.layout.widget_weather_4x2, granted, snapshot, condition, temperature, conditionText, range, freshness, Slots.FULL_FRESHNESS),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(
        val icon: Boolean = false,
        val condition: Boolean = false,
        val range: Boolean = false,
        val freshness: Boolean = false
    ) {
        TEMP,
        TEMP_ICON(icon = true),
        FULL(icon = true, condition = true, range = true),
        FULL_FRESHNESS(icon = true, condition = true, range = true, freshness = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        granted: Boolean,
        snapshot: WeatherSnapshot,
        condition: WeatherCondition,
        temperature: String,
        conditionText: String,
        range: String?,
        freshness: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.weatherTemp, temperature)
        // Dim the reading rather than hiding it once it is genuinely old.
        setTextColor(
            R.id.weatherTemp,
            context.getColor(
                if (snapshot.isVeryStale() || !granted) R.color.text_secondary
                else R.color.text_display
            )
        )

        if (slots.icon) {
            setImageViewResource(R.id.weatherIcon, condition.iconRes)
            setFloat(R.id.weatherIcon, "setAlpha", if (granted && snapshot.hasReading) 1f else 0.35f)
        }
        if (slots.condition) {
            setTextViewText(R.id.weatherCondition, conditionText)
        }
        if (slots.range) {
            setTextViewText(R.id.weatherRange, range ?: "")
        }
        if (slots.freshness) {
            setTextViewText(R.id.weatherFreshness, freshness ?: "")
        }

        // Tapping asks for a refresh when we can act on it, and otherwise opens the app,
        // which is where the missing permission can actually be granted.
        setOnClickPendingIntent(
            R.id.widgetWeatherRoot,
            if (granted) refreshPendingIntent(context) else openAppPendingIntent(context)
        )
    }

    private fun freshnessLabel(
        context: Context,
        granted: Boolean,
        snapshot: WeatherSnapshot
    ): String? {
        if (!granted || !snapshot.hasReading) return null
        val ageMinutes = ((System.currentTimeMillis() - snapshot.updatedAt) / 60_000L).toInt()
        return when {
            ageMinutes < 1 -> context.getString(R.string.widget_weather_just_now)
            ageMinutes < 60 -> context.getString(R.string.widget_weather_minutes_ago, ageMinutes)
            else -> context.getString(R.string.widget_weather_hours_ago, ageMinutes / 60)
        }
    }

    /** Open-Meteo already converted server-side, so this only rounds and adds the glyph. */
    private fun formatDegrees(context: Context, value: Float, isFahrenheit: Boolean): String =
        context.getString(
            if (isFahrenheit) R.string.widget_weather_degrees_f else R.string.widget_weather_degrees_c,
            value.roundToInt()
        )

    private fun refreshPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            400,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_REFRESH_WEATHER
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            401,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
