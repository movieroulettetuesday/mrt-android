package com.movieroulettetuesday.app.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.movieroulettetuesday.app.BuildConfig
import com.movieroulettetuesday.app.catalog.CatalogCache
import com.movieroulettetuesday.app.catalog.CatalogRefresher
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.RemoteCatalogSource
import com.movieroulettetuesday.app.catalog.RouletteCategory
import com.movieroulettetuesday.app.catalog.displayHex
import com.movieroulettetuesday.app.episodes.EpisodeFeed
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.episodes.RssFeedParser
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Pushes the latest episode and last spin to the widget (iOS `WidgetBridge`). Best-effort: a widget
 * problem never affects the app. [refresh] is replaceable in tests.
 */
class WidgetBridge(
    private val store: WidgetSnapshotStore,
    private val refresh: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun publishLatestEpisode(episodes: List<PodcastEpisode>) {
        val latest = WidgetSnapshot.latest(episodes) ?: return
        if (store.update(clock()) { it.copy(latestEpisode = WidgetSnapshot.EpisodeInfo.of(latest)) }) refresh()
    }

    fun publishSpin(movie: Movie, category: RouletteCategory, at: Long = clock()) {
        val info = WidgetSnapshot.SpinInfo(movie.id, movie.title, movie.year, category.displayName, category.displayHex, at)
        if (store.update(clock()) { it.copy(lastSpin = info) }) refresh()
    }

    private var lastForegroundDay: String? = null

    /**
     * The app came to the front. A widget left alone overnight (Doze, a missed alarm) can still show
     * yesterday's pick, so re-render once per local day from here. Cheap: one refresh per day, none
     * on later launches the same day.
     */
    fun appForegrounded(now: Long = clock()) {
        val day = SpinOfTheDay.dayKey(now)
        if (day == lastForegroundDay) return
        lastForegroundDay = day
        refresh()
    }

    /** A refreshed movie list was cached; let the widget re-read it. */
    fun catalogUpdated() = refresh()

    /** Current on-disk snapshot (latest episode, last spin); null if none has been written. */
    fun snapshot(): WidgetSnapshot? = store.load()

    companion object {
        fun create(context: Context): WidgetBridge {
            val app = context.applicationContext
            return WidgetBridge(WidgetSnapshotStore(File(app.filesDir, WidgetSnapshotStore.FILE_NAME)), refresh = { SpinOfTheDayWidget.refreshAll(app) })
        }
    }
}

private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Re-renders every placed widget (no-op when none are placed). */
fun SpinOfTheDayWidget.Companion.refreshAll(context: Context) {
    widgetScope.launch {
        runCatching {
            refreshIfPlaced(
                hasWidgets = { GlanceAppWidgetManager(context).getGlanceIds(SpinOfTheDayWidget::class.java).isNotEmpty() },
                rearmMidnight = {},
                render = { SpinOfTheDayWidget().updateAll(context) },
            )
        }
    }
}

/**
 * The date, time zone, clock, package update, or reboot event fired: the pending midnight refresh
 * may be stale and the rendered widget may be outdated, so re-arm and re-render. Does nothing when
 * no widget is placed. Calls [onFinished] in `finally` so BroadcastReceiver `goAsync()` finishes cleanly.
 */
fun SpinOfTheDayWidget.Companion.clockChanged(context: Context, onFinished: () -> Unit = {}) {
    widgetScope.launch {
        try {
            runCatching {
                refreshIfPlaced(
                    hasWidgets = { GlanceAppWidgetManager(context).getGlanceIds(SpinOfTheDayWidget::class.java).isNotEmpty() },
                    rearmMidnight = { WidgetMidnightRefresh.schedule(context) },
                    render = { SpinOfTheDayWidget().updateAll(context) },
                )
            }
        } finally {
            onFinished()
        }
    }
}

/** The one refresh rule: nothing happens unless a widget is on a home screen. Returns whether it rendered. */
internal suspend fun refreshIfPlaced(
    hasWidgets: suspend () -> Boolean,
    rearmMidnight: () -> Unit,
    render: suspend () -> Unit,
): Boolean {
    if (!hasWidgets()) return false
    rearmMidnight()
    render()
    return true
}

class SpinOfTheDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = SpinOfTheDayWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetMidnightRefresh.schedule(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WidgetMidnightRefresh.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetMidnightRefresh.cancel(context)
    }
}

/** Midnight brings a new Spin of the Day (iOS timeline policy `.after(nextRefresh)`). */
object WidgetMidnightRefresh {
    const val UNIQUE_NAME = "widget-midnight-refresh"

    fun schedule(context: Context, now: Long = System.currentTimeMillis()) {
        val delay = maxOf(5_000L, SpinOfTheDay.nextRefresh(now) - now + 5_000L) // a little past midnight
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
    }
}

class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        val placed = runCatching {
            GlanceAppWidgetManager(app).getGlanceIds(SpinOfTheDayWidget::class.java).isNotEmpty()
        }.getOrDefault(false)
        if (!placed) return Result.success()
        refreshWidgetDataBestEffort(app)
        runCatching { SpinOfTheDayWidget().updateAll(app) }
        WidgetMidnightRefresh.schedule(app)
        return Result.success()
    }

    companion object {
        /**
         * Best-effort background refresh of catalog + RSS latest episode before re-rendering
         * placed widgets, so widgets stay fresh even when the user hasn't opened the app.
         */
        internal fun refreshWidgetDataBestEffort(
            context: Context,
            refreshCatalog: () -> Unit = {
                val cache = CatalogCache(File(context.filesDir, CatalogCache.FILE_NAME), BuildConfig.VERSION_CODE.toString())
                CatalogRefresher(RemoteCatalogSource(), cache).refresh()
            },
            fetchEpisodes: () -> List<PodcastEpisode> = {
                RssFeedParser.parse(EpisodeFeed.httpGet(EpisodeFeed.URL)).episodes
            },
            snapshotStore: WidgetSnapshotStore = WidgetSnapshotStore(File(context.filesDir, WidgetSnapshotStore.FILE_NAME)),
            clock: () -> Long = System::currentTimeMillis,
        ) {
            runCatching { refreshCatalog() }
            runCatching {
                val latest = WidgetSnapshot.latest(fetchEpisodes()) ?: return@runCatching
                snapshotStore.update(clock()) { it.copy(latestEpisode = WidgetSnapshot.EpisodeInfo.of(latest)) }
            }
        }
    }
}
