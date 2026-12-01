package com.greenthumbplantcare.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import site.xmpp.greenthumb.core.platform.HomeWidgets

/** The plants widget for the «First steps» card: is it placed, and the launcher's «Add to home screen» dialog. */
class AndroidHomeWidgets(context: Context) : HomeWidgets {
    private val context = context.applicationContext
    private val manager = AppWidgetManager.getInstance(this.context)
    private val provider = ComponentName(this.context, PlantsWidgetReceiver::class.java)

    override fun isPlaced(): Boolean = manager.getAppWidgetIds(provider).isNotEmpty()

    // requestPinAppWidget exists from Android 8 (API 26); the launcher may still not support it.
    override fun requestPin(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        return manager.requestPinAppWidget(provider, null, null)
    }
}
