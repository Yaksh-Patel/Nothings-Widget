package com.yaksh.nothingwidgets.widget.renderers

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.widget.RemoteViews
import com.yaksh.nothingwidgets.R
import com.yaksh.nothingwidgets.data.WidgetPrefs
import com.yaksh.nothingwidgets.data.WidgetTheme
import com.yaksh.nothingwidgets.data.WidgetThemes
import com.yaksh.nothingwidgets.util.TorchController
import com.yaksh.nothingwidgets.widget.TorchWidgetProvider
import com.yaksh.nothingwidgets.widget.WidgetActionReceiver

/**
 * Flashlight toggle.
 *
 * Rendering is synchronous, so it draws from the state cached in [WidgetPrefs] rather than
 * blocking on a [android.hardware.camera2.CameraManager.TorchCallback]. The cache is
 * written by whoever actually changed the torch — [WidgetActionReceiver] on tap, or the
 * long-lived callback in the sensor service when live sync is on — so it is only stale if
 * another app changed the torch while nothing of ours was listening. The next tap corrects
 * it either way, because the toggle re-reads the live state before flipping.
 */
object TorchWidgetRenderer : WidgetRenderer {

    override val providerClass: Class<out AppWidgetProvider> = TorchWidgetProvider::class.java

    override val nameRes: Int = R.string.widget_torch_name


    override val descriptionRes: Int = R.string.widget_torch_description

    override val settingsLayout: Int = R.layout.settings_live_sync

    override val liveSyncTarget: WidgetPrefs.LiveSyncTarget =
        WidgetPrefs.LiveSyncTarget.TORCH

    override fun isAvailable(context: Context): Boolean = TorchController.hasTorch(context)

    override fun update(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val hasTorch = TorchController.hasTorch(context)
        val isOn = hasTorch && WidgetPrefs.isTorchOn(context)
        val theme = WidgetThemes.resolve(context)

        val views = RemoteViews(
            mapOf(
                SizeF(40f, 40f) to build(context, theme, R.layout.widget_torch_1x1, hasTorch, isOn, withLabel = false),
                SizeF(110f, 40f) to build(context, theme, R.layout.widget_torch_2x1, hasTorch, isOn, withLabel = true),
                SizeF(110f, 110f) to build(context, theme, R.layout.widget_torch_2x2, hasTorch, isOn, withLabel = true),
            )
        )

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun build(
        context: Context,
        theme: WidgetTheme,
        layoutId: Int,
        hasTorch: Boolean,
        isOn: Boolean,
        withLabel: Boolean
    ): RemoteViews = RemoteViews(context.packageName, layoutId).apply {
        ThemeApplier.card(this, R.id.widgetTorchRoot, theme)
        setImageViewResource(
            R.id.torchIcon,
            if (isOn) R.drawable.ic_torch_on else R.drawable.ic_torch_off
        )
        ThemeApplier.orb(this, R.id.torchOrb, R.id.torchIcon, isOn, theme)

        // The card is the one thing TalkBack focuses (the orb and label are hidden from it
        // in the layouts), so it carries the state: "Torch, on".
        setContentDescription(
            R.id.widgetTorchRoot,
            context.getString(
                when {
                    !hasTorch -> R.string.widget_torch_a11y_unavailable
                    isOn -> R.string.widget_torch_a11y_on
                    else -> R.string.widget_torch_a11y_off
                }
            )
        )

        if (withLabel) {
            setTextColor(R.id.torchLabel, theme.textPrimary)
            setTextViewText(
                R.id.torchLabel,
                context.getString(
                    when {
                        !hasTorch -> R.string.widget_torch_unavailable
                        isOn -> R.string.widget_torch_on
                        else -> R.string.widget_torch_off
                    }
                )
            )
        }

        // A phone with no flash unit gets a dead widget rather than a tap that silently
        // does nothing.
        if (hasTorch) {
            val toggle = togglePendingIntent(context)
            setOnClickPendingIntent(R.id.torchOrb, toggle)
            setOnClickPendingIntent(R.id.widgetTorchRoot, toggle)
        }
    }

    private fun togglePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            300,
            Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_TOGGLE_TORCH
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
