/** Twice a day the copy is refreshed, so the widgets stay current. Scheduled payments and their reminders are gone (2026-12-09). */
package org.curodav.purse

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.curodav.purse.data.Purse

private const val OLD_CHANNEL = "scheduled"

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val purse = Purse.get(applicationContext)
        try { purse.sync() } catch (e: Exception) { if (e is CancellationException) throw e }
        NotificationManagerCompat.from(applicationContext).deleteNotificationChannel(OLD_CHANNEL)
        refreshWidgets(applicationContext)
        return Result.success()
    }

    companion object {
        fun start(context: Context) = WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyWorker>(12, TimeUnit.HOURS).build())
    }
}
