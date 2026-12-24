package com.movieroulettetuesday.app.widget

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.movieroulettetuesday.app.BuildConfig
import com.movieroulettetuesday.app.catalog.CatalogCache
import com.movieroulettetuesday.app.episodes.CachedEpisodeFeed
import com.movieroulettetuesday.app.episodes.EpisodeFeed
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What makes the Spin of the Day widget re-render (iOS timeline reload, plus Android's clock/lifecycle events). */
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

    @Test fun clockReceiverIsRegisteredForDateTimeZoneClockUpdateAndBootChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(
            setOf(
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_BOOT_COMPLETED,
            ),
            WidgetClockReceiver.ACTIONS,
        )
        for (action in WidgetClockReceiver.ACTIONS) {
            val receivers = context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), PackageManager.MATCH_ALL)
            assertTrue(action, receivers.any { it.activityInfo.name == WidgetClockReceiver::class.java.name })
        }
    }

    @Test fun otherBroadcastsAreIgnored() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WidgetClockReceiver().onReceive(context, Intent(Intent.ACTION_BATTERY_LOW))
        assertFalse(Intent.ACTION_BATTERY_LOW in WidgetClockReceiver.ACTIONS)
    }

    @Test fun coldStartWidgetEntryLoadsNonBlankPickFromBundledFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        File(context.filesDir, CatalogCache.FILE_NAME).delete()
        File(context.filesDir, CatalogCache.FILE_NAME + ".meta").delete()
        File(context.filesDir, WidgetSnapshotStore.FILE_NAME).delete()
        File(context.filesDir, EpisodeFeed.CACHE_FILE).delete()

        val entry = WidgetEntry.load(context)
        assertNotNull("Cold-start widget must never have a null pick", entry.pick)
        assertTrue(entry.pick!!.movie.title.isNotBlank())
    }

    @Test fun widgetEntryPrefersCachedRemoteCatalogAndFallsBackToEpisodeCache() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = CatalogCache(File(context.filesDir, CatalogCache.FILE_NAME), BuildConfig.VERSION_CODE.toString())
        val epCacheFile = File(context.filesDir, EpisodeFeed.CACHE_FILE)
        val snapFile = File(context.filesDir, WidgetSnapshotStore.FILE_NAME)
        try {
            snapFile.delete()
            val remoteJson = """
                {"schemaVersion":2,
                 "categories":[{"id":"cat-live","name":"Live","colorHex":"#123456","movieIds":["live-movie-2026"]}],
                 "movies":[{"id":"live-movie-2026","title":"Live Widget Pick","year":2026,"genre":"Sci-Fi","categories":["cat-live"]}]}
            """.trimIndent().toByteArray()
            cache.save(remoteJson, 1_000L)
            val ep = PodcastEpisode(
                guid = "Buzzsprout-999",
                title = "Episode 193",
                pubDate = 1_766_400_000_000L,
                season = 5,
                episode = 10,
            )
            EpisodeFeed.saveCache(epCacheFile, CachedEpisodeFeed(fetchedAt = 1_000L, title = "MRT", episodes = listOf(ep)))

            val entry = WidgetEntry.load(context)
            assertEquals("live-movie-2026", entry.pick?.movie?.id)
            assertEquals("Live Widget Pick", entry.pick?.movie?.title)
            assertEquals("Buzzsprout-999", entry.latestEpisode?.guid)
            assertEquals("S5E10", entry.latestEpisode?.seasonEpisodeLabel)
        } finally {
            cache.clear()
            epCacheFile.delete()
            snapFile.delete()
        }
    }

    @Test fun openIntentMatchesIosParityForPickAndEmptyState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(null, SpinOfTheDayWidget.openIntent(context, WidgetEntry(pick = null)))

        val pickIntent = SpinOfTheDayWidget.openIntent(context, WidgetEntry.sample)
        assertEquals("mrt://movie/the-outsiders-1983", pickIntent?.dataString)
    }

    @Test fun backgroundWidgetRefreshUpdatesSnapshotAndSurvivesFailures() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = Files.createTempDirectory("wr-bg").toFile()
        val store = WidgetSnapshotStore(File(dir, WidgetSnapshotStore.FILE_NAME))
        val ep = PodcastEpisode(
            guid = "Buzzsprout-2026",
            title = "Holiday Special",
            pubDate = 1_766_500_000_000L,
            season = 5,
            episode = 12,
        )

        // Catalog refresh fails, RSS succeeds -> snapshot still updates cleanly without throwing.
        WidgetRefreshWorker.refreshWidgetDataBestEffort(
            context = context,
            refreshCatalog = { error("offline catalog") },
            fetchEpisodes = { listOf(ep) },
            snapshotStore = store,
            clock = { 5_000L },
        )
        assertEquals("Buzzsprout-2026", store.load()?.latestEpisode?.guid)

        // Both fail -> existing snapshot remains intact.
        WidgetRefreshWorker.refreshWidgetDataBestEffort(
            context = context,
            refreshCatalog = { error("offline") },
            fetchEpisodes = { error("offline") },
            snapshotStore = store,
            clock = { 6_000L },
        )
        assertEquals("Buzzsprout-2026", store.load()?.latestEpisode?.guid)
    }
}
