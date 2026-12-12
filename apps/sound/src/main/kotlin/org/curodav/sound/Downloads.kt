package org.curodav.sound

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.curodav.sdk.ApiException
import org.curodav.sound.music.MusicStore
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.downloadTrack
import org.curodav.sdk.Track

const val MUSIC_DOWNLOADS = "music-download"
const val PATH_TAG = "path:"
const val WIFI_TAG = "wifi"

/** Song downloads that go on when the app is left, and wait for a network when there is none. */
object Downloads {
    /**
     * One piece of work for each track not yet on the phone; asking again for one already under way changes nothing.
     * A song asked for by hand no longer waits for Wi-Fi: one still waiting for it (kept with the playlists) is asked again.
     */
    fun queueTracks(context: Context, tracks: List<Track>, wifi: Boolean = false) {
        // Settings, Downloads and storage can hold every download back for Wi-Fi.
        val wifiOnly = wifi || org.curodav.design.CurodavSettingsStore.get(context).wifiOnly
        val manager = WorkManager.getInstance(context)
        val waiting = tracks.associate { track ->
            track.path to runCatching { manager.getWorkInfosForUniqueWork("track:${track.path}").get().filter { !it.state.isFinished } }.getOrDefault(emptyList())
        }
        TrackProgress.added(context, waiting.values.count { it.isEmpty() })
        tracks.forEach { track ->
            val work = OneTimeWorkRequestBuilder<TrackWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setInputData(workDataOf("path" to track.path))
                .addTag(MUSIC_DOWNLOADS).addTag(PATH_TAG + track.path).apply { if (wifiOnly) addTag(WIFI_TAG) }.build()
            val before = waiting[track.path].orEmpty()
            val queued = before.all { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
            // Work queued by an older version carries no path, so the queue page could not name it.
            val again = before.isNotEmpty() && queued && (!wifiOnly || before.any { info -> info.tags.none { it.startsWith(PATH_TAG) } })
            manager.enqueueUniqueWork("track:${track.path}", if (again) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work)
        }
    }

    /** Stops one song's download; the notification's count drops by one. */
    fun cancelTrack(context: Context, path: String) {
        val manager = WorkManager.getInstance(context)
        val open = runCatching { manager.getWorkInfosForUniqueWork("track:$path").get().count { !it.state.isFinished } }.getOrDefault(0)
        manager.cancelUniqueWork("track:$path")
        if (open > 0) TrackProgress.cancelled(context, 1)
    }

    fun cancelTracks(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag(MUSIC_DOWNLOADS)
        context.getSharedPreferences("track-downloads", Context.MODE_PRIVATE).edit().clear().apply()
        org.curodav.design.CurodavNotify.cancel(context, 0x6d75)
    }
}

class TrackWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val path = inputData.getString("path") ?: return Result.failure()
        val store = MusicStore.get(applicationContext)
        // The kept index holds the server's present number for the track.
        val track = store.tracks.firstOrNull { it.path == path } ?: return Result.failure()
        val connection = ConnectionStore(applicationContext).load() ?: return Result.failure()
        val client = CurodavClient(connection)
        return try {
            val target = store.file(track)
            // Keeps the free room asked for under Settings, Downloads and storage.
            if (!target.exists() && !org.curodav.design.CurodavStorage.hasRoom(applicationContext, 0L)) {
                TrackProgress.ended(applicationContext, id, false)
                return Result.failure()
            }
            if (!target.exists()) client.downloadTrack(track, target)
            TrackProgress.ended(applicationContext, id, true)
            Result.success()
        } catch (e: ApiException) {
            if (e.status >= 500 && runAttemptCount < 3) Result.retry() else Result.failure().also { TrackProgress.ended(applicationContext, id, false) }
        } catch (e: java.io.IOException) {
            if (runAttemptCount < 5) Result.retry() else Result.failure().also { TrackProgress.ended(applicationContext, id, false) }
        } finally {
            client.close()
        }
    }
}

/**
 * One notification for a batch of song downloads: a quiet progress line while songs are still waiting, then one
 * line saying how many arrived (and how many could not be fetched).
 */
object TrackProgress {
    private const val ID = 0x6d75
    private const val GROUP = "org.curodav.sound.downloads"

    /** The batch grows by the songs just asked for; songs already waiting are not counted twice. */
    @Synchronized
    fun added(context: Context, count: Int) {
        val prefs = context.getSharedPreferences("track-downloads", Context.MODE_PRIVATE)
        prefs.edit().putInt("total", prefs.getInt("total", 0) + count).commit()
    }

    @Synchronized
    fun ended(context: Context, @Suppress("UNUSED_PARAMETER") self: java.util.UUID, ok: Boolean) {
        val prefs = context.getSharedPreferences("track-downloads", Context.MODE_PRIVATE)
        show(context, prefs.getInt("total", 0), prefs.getInt("done", 0) + if (ok) 1 else 0, prefs.getInt("failed", 0) + if (ok) 0 else 1)
    }

    /** Songs taken off the queue by hand leave the batch without counting as failed. */
    @Synchronized
    fun cancelled(context: Context, count: Int) {
        val prefs = context.getSharedPreferences("track-downloads", Context.MODE_PRIVATE)
        val total = (prefs.getInt("total", 0) - count).coerceAtLeast(0)
        val done = prefs.getInt("done", 0)
        val failed = prefs.getInt("failed", 0)
        // The notification shows only once a song has ended, so before that there is nothing to redraw.
        if (done + failed > 0) show(context, total, done, failed)
        else if (total == 0) prefs.edit().clear().commit() else prefs.edit().putInt("total", total).commit()
    }

    private fun show(context: Context, total: Int, done: Int, failed: Int) {
        val prefs = context.getSharedPreferences("track-downloads", Context.MODE_PRIVATE)
        // Counted, not asked of WorkManager: songs finishing at the same moment still see each other as running.
        val waiting = (total - done - failed).coerceAtLeast(0)
        org.curodav.design.CurodavNotify.channels(context, listOf(org.curodav.design.CurodavChannel("music-downloads", "Song downloads", "Songs being kept on the phone")))
        val open = android.app.PendingIntent.getActivity(context, ID, android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val builder = org.curodav.design.CurodavNotify.builder(context, "music-downloads", R.drawable.ic_notification, GROUP).setContentIntent(open)
        if (waiting > 0) {
            prefs.edit().putInt("total", total).putInt("done", done).putInt("failed", failed).commit()
            builder.setContentTitle("Downloading songs").setContentText("$done on the phone, $waiting to go").setProgress(done + failed + waiting, done + failed, false)
                .setOngoing(true).setOnlyAlertOnce(true).setAutoCancel(false)
        } else {
            prefs.edit().clear().commit()
            builder.setContentTitle(if (done == 1) "1 song is on the phone" else "$done songs are on the phone")
                .setContentText(if (failed == 0) "They play without a connection." else "$failed could not be downloaded; asking again tries them once more.")
        }
        org.curodav.design.CurodavNotify.show(context, ID, builder.build(), GROUP, R.drawable.ic_notification, "Sound")
    }
}
