package com.movieroulettetuesday.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * The Spin of the Day changes at local midnight (iOS timeline policy `.after(nextRefresh)`). When the
 * date, time zone, clock, app package, or boot state changes, the pending midnight refresh may be
 * wrong and the widget on screen may be outdated or blank: re-arm the midnight refresh and re-render
 * every placed widget. Uses [goAsync] so Android doesn't kill the process mid-update.
 */
class WidgetClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val app = context.applicationContext
        val pending = runCatching { goAsync() }.getOrNull()
        SpinOfTheDayWidget.clockChanged(app) { pending?.finish() }
    }

    companion object {
        val ACTIONS = setOf(
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_BOOT_COMPLETED,
        )
    }
}
