package com.movieroulettetuesday.app.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.actions.DeepLink
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class WhereToWatchWorkTest {
    private val app get() = ApplicationProvider.getApplicationContext<MrtApplication>()
    private val one = listOf(WhereToWatchAlert("tremors-1990", "Tremors", 1990, listOf("Hulu")))

    @Test
    fun notificationOpensTheMoviesWhereToWatchSection() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(WhereToWatchNotifierImpl(app).notify(one))
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("where-to-watch", n.channelId)
        assertEquals("Now streaming on Hulu", n.extras.getString("android.title"))
        val intent: Intent = shadowOf(n.contentIntent).savedIntent
        assertEquals(DeepLink.WhereToWatch("tremors-1990").toUri(), intent.data)
        assertEquals(MrtActivity::class.java.name, intent.component!!.className)
        assertEquals(DeepLink.WhereToWatch("tremors-1990"), DeepLink.parse(intent))
    }

    @Test
    fun severalAlertsOpenTheWatchlist() {
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(WhereToWatchNotifierImpl(app).notify(one + WhereToWatchAlert("alien-1979", "Alien", 1979, listOf("Max"))))
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals(DeepLink.Watchlist, DeepLink.parse(shadowOf(n.contentIntent).savedIntent))
    }

    @Test
    fun noPermissionNoNotification() {
        shadowOf(app as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(false, WhereToWatchNotifierImpl(app).notify(one))
        assertTrue(shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
    }

    @Test
    fun workerRunsCheckerAndSucceeds() = runTest {
        app.preferences.setWhereToWatchAlerts(true)
        var refreshes = 0
        app.whereToWatchChecker = WhereToWatchChecker(app.preferences, app.whereToWatchStore, { emptySet() }, { com.movieroulettetuesday.app.movies.MyServices() },
            { false }, refreshCatalog = { refreshes++ })
        val worker = TestListenableWorkerBuilder<WhereToWatchWorker>(app).build()
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, refreshes)
        app.preferences.setWhereToWatchAlerts(false)
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, refreshes) // off: no network work
    }

    @Test
    fun scheduleIsUniqueTwelveHourlyAndCancels() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        WhereToWatchSchedule.schedule(app)
        WhereToWatchSchedule.schedule(app)
        val wm = WorkManager.getInstance(app)
        val infos = wm.getWorkInfosForUniqueWork(WhereToWatchSchedule.UNIQUE_NAME).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos[0].state)
        assertEquals(TimeUnit.HOURS.toMillis(12), infos[0].periodicityInfo!!.repeatIntervalMillis)
        WhereToWatchSchedule.cancel(app)
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfosForUniqueWork(WhereToWatchSchedule.UNIQUE_NAME).get()[0].state)
    }
}
