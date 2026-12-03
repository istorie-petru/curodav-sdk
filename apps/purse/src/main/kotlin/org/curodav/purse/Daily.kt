/** Twice a day: the copy is refreshed, and a payment due tomorrow is announced once. */
package org.curodav.purse

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.curodav.design.CurodavChannel
import org.curodav.design.CurodavNotify
import org.curodav.purse.data.Amounts
import org.curodav.purse.data.Purse

private const val CHANNEL = "scheduled"
private const val GROUP = "org.curodav.purse.scheduled"

class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val purse = Purse.get(applicationContext)
        try { purse.sync() } catch (e: Exception) { if (e is CancellationException) throw e }
        val kept = purse.state.value.kept
        val tomorrow = LocalDate.now().plusDays(1).toString()
        val told = applicationContext.getSharedPreferences("told", Context.MODE_PRIVATE)
        if (!Settings.get(applicationContext).flow.value.reminders) return Result.success()
        CurodavNotify.channels(applicationContext, listOf(CurodavChannel(CHANNEL, "Scheduled payments", "The day before a payment is due")))
        kept.overview.scheduled.filter { it.date == tomorrow && !told.getBoolean(it.uid + it.date, false) }.forEach { row ->
            val currency = kept.overview.accounts.firstOrNull { it.uid == row.account_uid }?.currency.orEmpty()
            val open = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            // A locked phone shows that something is due, not what or how much.
            val hidden = CurodavNotify.builder(applicationContext, CHANNEL, R.drawable.ic_notification, GROUP).setContentTitle("A payment is due tomorrow").build()
            val full = CurodavNotify.builder(applicationContext, CHANNEL, R.drawable.ic_notification, GROUP).setContentIntent(open)
                .setContentTitle("${row.description.ifBlank { "A payment" }} is due tomorrow").setContentText("${Amounts.text(row.amount)} $currency")
                .setVisibility(android.app.Notification.VISIBILITY_PRIVATE).setPublicVersion(hidden)
            CurodavNotify.show(applicationContext, (row.uid + row.date).hashCode(), full.build(), GROUP, R.drawable.ic_notification, "Purse")
            told.edit().putBoolean(row.uid + row.date, true).apply()
        }
        return Result.success()
    }

    companion object {
        fun start(context: Context) = WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DailyWorker>(12, TimeUnit.HOURS).build())
    }
}
