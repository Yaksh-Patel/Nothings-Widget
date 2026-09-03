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
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.util.StorageReader
import com.yaksh.nothingwidgets.util.StorageSnapshot
import com.yaksh.nothingwidgets.widget.StorageWidgetProvider

/**
 * Free internal storage on the shared dot ring.
 *
 * Deliberately modelled on the battery widget rather than inverted: the ring shows what is
 * *left*, the hero number is what is left, and red means there is nearly none left. A ring
 * that filled up as the disk filled would disagree with a "GB free" number sitting inside
 * it.
 *
 * The hero is a size rather than a percentage because free space is what people act on —
 * "12 GB" tells you whether the update will install; "5%" does not. The ring carries the
 * proportion.
 *
 * No permission, no service, no listener. Storage moves slowly, so a 30-minute
 * `updatePeriodMillis` plus a render on placement and resize is enough.
 */
object StorageWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = StorageWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_storage_name

    private const val RING_SIDE_DP = 120

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val state = StorageReader.snapshot(context)

        val value = if (state.isUsable) {
            Formatter.formatShortFileSize(context, state.freeBytes)
        } else {
            context.getString(R.string.widget_storage_unavailable)
        }
        val label = context.getString(
            if (state.isLow) R.string.widget_storage_free_low else R.string.widget_storage_free
        )
        val detail = if (state.isUsable) {
            context.getString(
                R.string.widget_storage_of_total,
                Formatter.formatShortFileSize(context, state.totalBytes)
            )
        } else {
            null
        }

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, R.layout.widget_storage_1x1, state, value, label, detail, Slots.VALUE),
                SizeF(110f, 40f) to build(context, R.layout.widget_storage_2x1, state, value, label, detail, Slots.VALUE_ICON),
                SizeF(110f, 110f) to build(context, R.layout.widget_storage_2x2, state, value, label, detail, Slots.VALUE_LABEL_RING),
                SizeF(250f, 110f) to build(context, R.layout.widget_storage_4x2, state, value, label, detail, Slots.VALUE_LABEL_RING_DETAIL),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    /** Which of the optional views a given layout actually contains. */
    private enum class Slots(
        val icon: Boolean = false,
        val label: Boolean = false,
        val ring: Boolean = false,
        val detail: Boolean = false
    ) {
        VALUE,
        VALUE_ICON(icon = true),
        VALUE_LABEL_RING(label = true, ring = true),
        VALUE_LABEL_RING_DETAIL(label = true, ring = true, detail = true),
    }

    private fun build(
        context: Context,
        layoutId: Int,
        state: StorageSnapshot,
        value: String,
        label: String,
        detail: String?,
        slots: Slots
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        setTextViewText(R.id.storageValue, value)
        setTextColor(
            R.id.storageValue,
            context.getColor(if (state.isLow) R.color.nothing_red else R.color.text_display)
        )

        if (slots.label) {
            setTextViewText(R.id.storageLabel, label)
        }
        if (slots.ring) {
            setImageViewBitmap(
                R.id.storageRing,
                WidgetArtFactory.dotRingBitmap(
                    context = context,
                    sideDp = RING_SIDE_DP,
                    progress = state.freeFraction,
                    enabled = state.isUsable,
                    style = if (state.isLow) {
                        WidgetArtFactory.DotRingStyle.ALERT
                    } else {
                        WidgetArtFactory.DotRingStyle.PROGRESS
                    }
                )
            )
        }
        if (slots.detail && detail != null) {
            setTextViewText(R.id.storageDetail, detail)
        }

        setOnClickPendingIntent(R.id.widgetStorageRoot, storageSettingsPendingIntent(context))
    }

    private fun storageSettingsPendingIntent(context: Context): PendingIntent {
        val target = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
            .takeIf { it.resolveActivity(context.packageManager) != null }
            ?: Intent(Settings.ACTION_SETTINGS).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }

        return PendingIntent.getActivity(
            context,
            105,
            target,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
