package com.movieroulettetuesday.app.widget

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What makes the Spin of the Day widget re-render (iOS timeline reload, plus Android's clock events). */
@RunWith(AndroidJUnit4::class)
class WidgetRefreshTest {
    private fun bridge(refresh: () -> Unit): WidgetBridge {
        val dir = Files.createTempDirectory("wr").toFile()
        return WidgetBridge(WidgetSnapshotStore(File(dir, WidgetSnapshotStore.FILE_NAME)), refresh = refresh, clock = { 0L })
    }

    @Test fun foregroundRefreshesOncePerLocalDay() {
        var refreshes = 0
        val b = bridge { refreshes++ }
        val day1 = java.time.LocalDate.of(2026, 12, 11).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val day1Later = day1 + 3_600_000L
        val day2 = java.time.LocalDate.of(2026, 12, 12).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        b.appForegrounded(day1)
        assertEquals(1, refreshes)
        b.appForegrounded(day1Later)
        assertEquals(1, refreshes)
        b.appForegrounded(day2)
        assertEquals(2, refreshes)
    }

    @Test fun nothingIsRenderedOrRearmedWhenNoWidgetIsPlaced() = runTest {
        var rearmed = 0
        var rendered = 0
        val result = refreshIfPlaced(hasWidgets = { false }, rearmMidnight = { rearmed++ }, render = { rendered++ })
        assertFalse(result)
        assertEquals(0, rearmed)
        assertEquals(0, rendered)
    }

    @Test fun aPlacedWidgetIsRearmedThenRendered() = runTest {
        val order = mutableListOf<String>()
        val result = refreshIfPlaced(hasWidgets = { true }, rearmMidnight = { order += "rearm" }, render = { order += "render" })
        assertTrue(result)
        assertEquals(listOf("rearm", "render"), order)
    }

    @Test fun clockReceiverIsRegisteredForDateTimeZoneAndClockChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            setOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED),
            WidgetClockReceiver.ACTIONS,
        )
        for (action in WidgetClockReceiver.ACTIONS) {
            val receivers = context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), PackageManager.MATCH_ALL)
            assertTrue(action, receivers.any { it.activityInfo.name == WidgetClockReceiver::class.java.name })
        }
    }

    @Test fun otherBroadcastsAreIgnored() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // No widget is placed under test, and an unrelated action returns before touching anything.
        WidgetClockReceiver().onReceive(context, Intent(Intent.ACTION_BATTERY_LOW))
        assertFalse(Intent.ACTION_BATTERY_LOW in WidgetClockReceiver.ACTIONS)
    }
}
