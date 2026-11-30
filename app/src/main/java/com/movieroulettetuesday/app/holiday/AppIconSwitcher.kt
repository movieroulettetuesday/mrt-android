package com.movieroulettetuesday.app.holiday

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Switches the launcher icon between the two activity-aliases in the manifest. Opt-in only (Matthew,
 * Nov 29 2026): some launchers (Samsung One UI) drop the home-screen icon when it switches, so the app
 * never switches on its own. DONT_KILL_APP keeps the app running; the launcher refreshes by itself.
 */
class AppIconSwitcher(private val context: Context) {
    enum class Icon(val alias: String) { Classic(".MainActivity"), Holiday(".HolidayLauncher") }

    private fun component(icon: Icon) = ComponentName(context.packageName, context.packageName + icon.alias)

    val current: Icon
        get() {
            val pm = context.packageManager
            val state = pm.getComponentEnabledSetting(component(Icon.Holiday))
            return if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) Icon.Holiday else Icon.Classic
        }

    fun set(icon: Icon) {
        if (icon == current) return
        val pm = context.packageManager
        // Enable the new entry first so there is never a moment with no launcher icon.
        pm.setComponentEnabledSetting(component(icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        val other = if (icon == Icon.Holiday) Icon.Classic else Icon.Holiday
        val otherState = if (other == Icon.Classic) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        pm.setComponentEnabledSetting(component(other), otherState, PackageManager.DONT_KILL_APP)
    }
}
