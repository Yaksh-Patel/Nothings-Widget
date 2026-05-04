package com.yaksh.nothingwidgets.widget

import android.content.Context
import com.yaksh.nothingwidgets.data.WidgetPrefs

class FidgetSpinnerWidgetProvider : BaseNothingWidgetProvider() {

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetPrefs.clearFidget(context, appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}
