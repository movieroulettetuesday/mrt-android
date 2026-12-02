package com.movieroulettetuesday.app.holiday

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.data.InMemoryKeyValueStore
import com.movieroulettetuesday.app.settings.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppIconSwitcherTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val pm = ctx.packageManager
    private fun cn(alias: String) = ComponentName(ctx.packageName, ctx.packageName + alias)
    private fun enabled(alias: String, defaultOn: Boolean): Boolean = when (pm.getComponentEnabledSetting(cn(alias))) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
        else -> defaultOn
    }

    @Test fun classicByDefault_switchesBothWays_neverLeavesNoIcon() {
        val s = AppIconSwitcher(ctx)
        assertEquals(AppIconSwitcher.Icon.Classic, s.current)
        s.set(AppIconSwitcher.Icon.Holiday)
        assertEquals(AppIconSwitcher.Icon.Holiday, s.current)
        assertEquals(false, enabled(".MainActivity", true))
        assertEquals(true, enabled(".HolidayLauncher", false))
        s.set(AppIconSwitcher.Icon.Classic)
        assertEquals(AppIconSwitcher.Icon.Classic, s.current)
        assertEquals(true, enabled(".MainActivity", true))
        assertEquals(false, enabled(".HolidayLauncher", false))
    }

    @Test fun deepLinksTargetTheRealActivity() {
        val i = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("mrt://spin")).setPackage(ctx.packageName)
        val r = pm.queryIntentActivities(i, 0)
        assertEquals(listOf(MrtActivity::class.java.name), r.map { it.activityInfo.name })
    }

    @Test fun holidayAliasUsesSharedArtIcon() {
        val info = pm.getActivityInfo(cn(".HolidayLauncher"), PackageManager.MATCH_DISABLED_COMPONENTS)
        assertEquals(com.movieroulettetuesday.app.R.mipmap.ic_launcher_holiday, info.icon)
        org.junit.Assert.assertNotNull(ctx.getDrawable(com.movieroulettetuesday.app.R.mipmap.ic_launcher_holiday_foreground))
        org.junit.Assert.assertNotNull(ctx.getDrawable(com.movieroulettetuesday.app.R.drawable.widget_holiday_lights))
    }

    @Test fun holidayPrefsPersist() {
        val store = InMemoryKeyValueStore()
        val p = AppPreferences(store)
        assertEquals(true, p.holidayTheme.value)
        p.setHolidayTheme(false); p.markHolidayIconOffered(2026); p.markHolidayRevertAsked(2026)
        val again = AppPreferences(store)
        assertEquals(false, again.holidayTheme.value)
        assertEquals(2026, again.holidayIconOffered.value)
        assertEquals(2026, again.holidayRevertAsked.value)
    }
}
