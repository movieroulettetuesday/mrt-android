package com.movieroulettetuesday.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.movieroulettetuesday.app.MrtActivity
import com.movieroulettetuesday.app.MrtApplication
import com.movieroulettetuesday.app.R
import com.movieroulettetuesday.app.actions.DeepLink
import java.util.concurrent.TimeUnit

/** Local Where to Watch notification (no FCM, no server). Same permission rules as the new-episode alert. */
class WhereToWatchNotifierImpl(private val context: Context) : WhereToWatchNotifier {
    private fun ensureChannel() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_where_to_watch), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = context.getString(R.string.channel_where_to_watch_description)
        channel.setShowBadge(false)
        nm.createNotificationChannel(channel)
    }

    override fun notify(alerts: List<WhereToWatchAlert>): Boolean {
        val text = WhereToWatchDiff.text(alerts) ?: return false
        if (!NotificationAccess.canPost(context)) return false
        ensureChannel()
        // One movie: its Where to Watch section. Several: the watchlist.
        val link = alerts.singleOrNull()?.let { DeepLink.WhereToWatch(it.movieId) } ?: DeepLink.Watchlist
        val open = Intent(Intent.ACTION_VIEW, link.toUri(), context, MrtActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(context, link.toUri().hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_where_to_watch)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text.body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setGroup(CHANNEL_ID)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(TAG, NOTIFICATION_ID, n)
            true
        } catch (_: SecurityException) {
            false // Permission revoked between the check and the post.
        }
    }

    companion object {
        const val CHANNEL_ID = "where-to-watch"
        const val TAG = "where-to-watch"
        const val NOTIFICATION_ID = 2
    }
}

/** Periodic catalog refresh and compare. Android decides when it actually runs; network required. */
class WhereToWatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MrtApplication
        return if (app.whereToWatchChecker.checkNow()) Result.success() else Result.retry()
    }
}

object WhereToWatchSchedule {
    const val UNIQUE_NAME = "where-to-watch-check"
    /** The catalog changes a few times a week at most, and alerts are capped at one a week. */
    const val INTERVAL_HOURS = 12L

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<WhereToWatchWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            .setInitialDelay(INTERVAL_HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
    }
}
