package com.movieroulettetuesday.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The Spin of the Day changes at local midnight (iOS timeline policy `.after(nextRefresh)`). When the
 * date, the time zone or the clock changes, the pending midnight refresh is wrong and the picture on
 * screen may be yesterday's: re-arm the midnight refresh and re-render every placed widget.
 */
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val app = context.applicationContext
        SpinOfTheDayWidget.clockChanged(app)
    }

    companion object {
        val ACTIONS = setOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED)
    }
}
