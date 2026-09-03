package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.MainActivity
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.util.DataUsageReader
import com.yaksh.nothingwidgets.util.DataUsageSnapshot
import com.yaksh.nothingwidgets.widget.DataUsageWidgetProvider

/**
 * Mobile data used this calendar month, against a cap you set.
 *
 * Fills as it is spent and goes red past the cap — the same direction as screen time, and
 * for the same reason: this is an allowance being consumed, not a store being drained, and
 * the interesting moment is crossing the line.
 *
 * Wi-Fi is reported on the widest face but never counted toward the ring. It is not
 * metered, so folding it into the same number would make the figure meaningless for the
 * one question this widget answers.
 *
 * Shares its permission with the screen time widget: both need `PACKAGE_USAGE_STATS`, so
 * granting it once covers both.
 */
object DataUsageWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = DataUsageWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_data_name

    private const val RING_SIDE_DP = 120
    private const val BYTES_PER_GB = 1_000_000_000L

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val granted = DataUsageReader.hasAccess(context)
        val capBytes = WidgetPrefs.readDataCapGb(context).toLong() * BYTES_PER_GB
        val state = if (granted) DataUsageReader.snapshot(context, capBytes) else null

        val value = when {
            !granted -> context.getString(R.string.widget_data_locked)
            state == null -> context.getString(R.string.widget_data_unavailable)
            else -> Formatter.formatShortFileSize(context, state.mobileBytes)
        }
        val label = context.getString(
            when {
                !granted -> R.string.widget_data_allow
                state == null -> R.string.widget_data_unavailable_label
                state.isOverCap -> R.string.widget_data_over
                else -> R.string.widget_data_mobile
            }
        )
        val wifi = state?.let {
            context.getString(
                R.string.widget_data_wifi,
                Formatter.formatShortFileSize(context, it.wifiBytes)
            )
        }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_data_1x1, granted, state, value, label, wifi, Slots.VALUE),
                SizeF(110f, 40f) to build(context, R.layout.widget_data_2x1, granted, state, value, label, wifi, Slots.VALUE_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_data_2x2, granted, state, value, label, wifi, Slots.VALUE_LABEL_RING),
                SizeF(250f, 110f) to build(context, R.layout.widget_data_4x2, granted, state, value, label, wifi, Slots.FULL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private enum class Slots(
        val icon: Boolean = false,
        val label: Boolean = false,
        val ring: Boolean = false,
        val wifi: Boolean = false
    ) {
        VALUE,
        VALUE_ICON(icon = true),
        VALUE_LABEL_RING(label = true, ring = true),
        FULL(label = true, ring = true, wifi = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        granted: Boolean,
        state: DataUsageSnapshot?,
        value: String,
        label: String,
        wifi: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.dataValue, value)
        setTextColor(
            R.id.dataValue,
            context.getColor(
                when {
                    !granted || state == null -> R.color.text_secondary
                    state.isOverCap -> R.color.nothing_red
                    else -> R.color.text_display
                }
            )
        )

        if (slots.icon) {
            setFloat(R.id.dataIcon, "setAlpha", if (state != null) 1f else 0.35f)
        }
        if (slots.label) {
            setTextViewText(R.id.dataLabel, label)
        }
        if (slots.ring) {
            setImageViewBitmap(
                R.id.dataRing,
                WidgetArtFactory.dotRingBitmap(
                    context = context,
                    sideDp = RING_SIDE_DP,
                    progress = state?.usedFraction ?: 0f,
                    enabled = state != null,
                    style = if (state?.isOverCap == true) {
                        WidgetArtFactory.DotRingStyle.ALERT
                    } else {
                        WidgetArtFactory.DotRingStyle.PROGRESS
                    }
                )
            )
        }
        if (slots.wifi) {
            setTextViewText(R.id.dataWifi, wifi ?: "")
        }

        setOnClickPendingIntent(
            R.id.widgetDataRoot,
            if (granted) dataSettingsPendingIntent(context) else openAppPendingIntent(context)
        )
    }

    private fun dataSettingsPendingIntent(context: Context): PendingIntent {
        val target = Intent(Settings.ACTION_DATA_USAGE_SETTINGS)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            .takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }

        return PendingIntent.getActivity(
            context, 700, target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun openAppPendingIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 701,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
