package org.curodav.sound

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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

/** Song downloads that go on when the app is left, and wait for a network when there is none. */
object Downloads {
    /** One piece of work for each track not yet on the phone; asking again for one already waiting changes nothing. */
    fun queueTracks(context: Context, tracks: List<Track>, wifiOnly: Boolean = false) {
        val manager = WorkManager.getInstance(context)
        val fresh = tracks.count { track ->
            runCatching { manager.getWorkInfosForUniqueWork("track:${track.path}").get().none { !it.state.isFinished } }.getOrDefault(true)
        }
        TrackProgress.added(context, fresh)
        tracks.forEach { track ->
            val work = OneTimeWorkRequestBuilder<TrackWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setInputData(workDataOf("path" to track.path))
                .addTag(MUSIC_DOWNLOADS).build()
            manager.enqueueUniqueWork("track:${track.path}", ExistingWorkPolicy.KEEP, work)
        }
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
        val done = prefs.getInt("done", 0) + if (ok) 1 else 0
        val failed = prefs.getInt("failed", 0) + if (ok) 0 else 1
        // Counted, not asked of WorkManager: songs finishing at the same moment still see each other as running.
        val waiting = (prefs.getInt("total", 0) - done - failed).coerceAtLeast(0)
        org.curodav.design.CurodavNotify.channels(context, listOf(org.curodav.design.CurodavChannel("music-downloads", "Song downloads", "Songs being kept on the phone")))
        val open = android.app.PendingIntent.getActivity(context, ID, android.content.Intent(context, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            android.app.PendingIntent.FLAG_IMMUTABLE)
        val builder = org.curodav.design.CurodavNotify.builder(context, "music-downloads", R.drawable.ic_notification, GROUP).setContentIntent(open)
        if (waiting > 0) {
            prefs.edit().putInt("done", done).putInt("failed", failed).commit()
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
