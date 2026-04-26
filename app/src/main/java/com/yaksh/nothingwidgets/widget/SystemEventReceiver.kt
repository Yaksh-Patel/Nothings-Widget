package com.yaksh.nothingwidgets.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yaksh.nothingwidgets.data.WidgetPrefs

class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> WidgetPrefs.rollStepsToToday(context)
        }

        WidgetRenderCoordinator.updateAll(context)
        SensorServiceController.sync(context)
    }
}
