package org.curodav.captures

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.curodav.captures.data.BackupProgress
import org.curodav.captures.data.BackupStore
import org.curodav.captures.data.Local
import org.curodav.captures.data.Logic
import org.curodav.captures.data.Sent
import org.curodav.captures.data.UploadResult
import org.curodav.design.CurodavChannel
import org.curodav.design.CurodavNotify
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.UploadOffset
import org.curodav.sdk.finishCaptureUpload
import org.curodav.sdk.knownCaptures
import org.curodav.sdk.sendCaptureChunk
import org.curodav.sdk.startCaptureUpload
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Backup of the phone's chosen folders to the server: hashes each file once, asks the server which it already holds, and sends the rest
 * in chunks that resume where they stopped. It runs every hour under the user's conditions (Wi-Fi, charging) and at once from
 * "Back up now". Deleting on the phone never deletes on the server, and backup never deletes on the phone.
 */
object Backup {
    private const val PERIODIC = "captures-backup"
    private const val NOW = "captures-backup-now"
    const val CHANNEL = "backup"
    private const val NOTIFICATION = 7101
    const val CHUNK = 8 shl 20
    const val UPLOAD = "captures-upload"
    const val LIST = "list"

    fun channels(context: Context) = CurodavNotify.channels(context, listOf(
        CurodavChannel(CHANNEL, "Backup", "How many pictures and videos are still to be sent to your server"),
    ))

    /** Starts or stops the hourly backup to match the settings. */
    fun schedule(context: Context, settings: AppSettings) {
        val work = WorkManager.getInstance(context)
        if (!settings.backup) { work.cancelUniqueWork(PERIODIC); return }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(settings.charging)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.HOURS).setConstraints(constraints).build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** "Back up now": runs at once on any network the user allows, charging or not. */
    fun now(context: Context, settings: AppSettings) {
        val constraints = Constraints.Builder().setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Sends exactly these items now, on any network, whatever the folder and charging settings: the selection bar and the viewer of
     * On this phone, the photo picker in Photos and Share to Captures. The list waits in a small file the worker reads, since
     * WorkManager's own data holds only 10 KB.
     */
    fun upload(context: Context, items: List<Logic.Upload>) {
        if (items.isEmpty()) return
        val at = System.currentTimeMillis()
        val list = File(context.filesDir, "captures/uploads/$at-${items.hashCode().toUInt()}.txt").apply { parentFile?.mkdirs() }
        list.writeText(Logic.uploadLines(items))
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(workDataOf(LIST to list.path)).addTag(UPLOAD).build()
        WorkManager.getInstance(context).enqueueUniqueWork("$UPLOAD-$at", ExistingWorkPolicy.KEEP, request)
    }

    /**
     * Makes picked or shared items readable later, when the worker runs: a lasting read grant where the sending app allows one
     * (the photo picker does), else a copy in the app's own files, removed once sent. Runs off the main thread.
     */
    fun keep(context: Context, uris: List<Uri>): List<Logic.Upload> = uris.distinct().mapNotNull { uri ->
        val known = Local.describe(context, uri.toString())
        val lasting = known != null && known.second > 0 && runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); true
        }.getOrDefault(false)
        if (lasting) return@mapNotNull Logic.Upload(uri.toString())
        val name = known?.first?.substringAfterLast('/')?.ifBlank { null } ?: "shared-${System.currentTimeMillis()}"
        val copy = File(context.filesDir, "captures/incoming/${System.nanoTime()}-$name").apply { parentFile?.mkdirs() }
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input -> copy.outputStream().use { input.copyTo(it) } } != null
        }.getOrDefault(false)
        if (copied && copy.length() > 0) Logic.Upload(Uri.fromFile(copy).toString()) else { copy.delete(); null }
    }

    /** After an item was sent: its copy is removed and its lasting grant given back. */
    internal fun forget(context: Context, address: String) {
        val uri = Uri.parse(address)
        if (uri.scheme == "file") uri.path?.let { path -> if (path.contains("/captures/incoming/")) File(path).delete() }
        else runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(NOW)
        BackupStore.of(context).progress.value = BackupProgress()
    }

    internal fun notification(context: Context, progress: BackupProgress): Notification {
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction(MainActivity.OPEN_PHONE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return CurodavNotify.builder(context, CHANNEL, R.drawable.ic_notification, "captures-backup")
            .setContentTitle(if (progress.left == 1) "Backing up 1 item" else "Backing up ${progress.left} items")
            .setContentText(Logic.size(progress.leftBytes) + " left" + if (progress.sent > 0) " · ${progress.sent} sent" else "")
            .setOngoing(true).setAutoCancel(false).setOnlyAlertOnce(true).setContentIntent(open)
            .setProgress(progress.left + progress.sent, progress.sent, progress.left == 0)
            .build()
    }

    internal fun foreground(context: Context, progress: BackupProgress): ForegroundInfo {
        val note = notification(context, progress)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(NOTIFICATION, note)
    }
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val store = BackupStore.of(context)

    override suspend fun getForegroundInfo(): ForegroundInfo = Backup.foreground(applicationContext, store.progress.value)

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        inputData.getString(Backup.LIST)?.let { return@withContext uploadList(File(it)) }
        val context = applicationContext
        val connection = ConnectionStore(context).load() ?: return@withContext Result.success()
        val settings = SettingsStore(context).value
        if (!Local.allowed(context)) return@withContext Result.success()
        Backup.channels(context)
        val client = CurodavClient(connection)
        var sent = 0
        val refusedBefore = store.flow.value.replaceRefused
        try {
            val media = Local.media(context)
            store.prune(media)
            val chosen = settings.folders ?: Logic.defaultFolders(Local.folders(media))
            val candidates = media.filter { it.bucketId in chosen && (settings.videos || !it.video) }
            // Each file is read once for its hash; a changed file gets a new key and is read again.
            candidates.filter { it.hashKey !in store.flow.value.hashes }.chunked(50).forEach { batch ->
                if (isStopped) return@withContext Result.success()
                val found = batch.mapNotNull { item -> Local.sha256(context, item)?.let { item.hashKey to it } }.toMap()
                store.update { it.copy(hashes = it.hashes + found) }
            }
            // The server says which it holds, so nothing is sent twice.
            val unknown = candidates.mapNotNull { store.flow.value.hashes[it.hashKey] }.filter { it !in store.flow.value.onServer }.distinct()
            unknown.chunked(5000).forEach { part ->
                val held = client.knownCaptures(part)
                if (held.isNotEmpty()) store.update { m ->
                    // What the server already held counts as sent, so a later edit of it is recognised.
                    val ids = candidates.mapNotNull { c -> m.hashes[c.hashKey]?.let { h -> held[h]?.let { uid -> c.id.toString() to Sent(h, uid) } } }
                    m.copy(onServer = m.onServer + held.keys, sent = m.sent + ids)
                }
            }
            var waiting = Logic.waiting(candidates, chosen, settings.videos, store.flow.value.hashes, store.flow.value.onServer)
            if (waiting.isEmpty()) {
                store.update { it.copy(lastRun = System.currentTimeMillis(), lastSent = 0, lastError = "") }
                return@withContext Result.success()
            }
            show(BackupProgress(true, waiting.size, waiting.sumOf { it.size }, 0))
            runCatching { setForeground(Backup.foreground(context, store.progress.value)) }
            while (waiting.isNotEmpty()) {
                if (isStopped) break
                val item = waiting.first()
                val hash = store.flow.value.hashes[item.hashKey]
                val replaces = if (settings.edits == "replace" && hash != null) Logic.editOf(item.id, hash, store.flow.value.sent).orEmpty() else ""
                val uid = if (hash == null) null else send(client, item.name, item.size, hash, replaces) { Local.open(applicationContext, item) }
                if (uid != null && hash != null) {
                    sent++
                    store.update { m ->
                        val replaced = replaces.isNotEmpty() && uid == replaces
                        m.copy(onServer = m.onServer + hash, sent = m.sent + (item.id.toString() to Sent(hash, uid)),
                            replaced = if (replaced) m.replaced + (uid to System.currentTimeMillis()) else m.replaced)
                    }
                }
                waiting = waiting.drop(1)
                show(BackupProgress(true, waiting.size, waiting.sumOf { it.size }, sent, waiting.firstOrNull()?.name.orEmpty()))
            }
            if (sent > 0) refreshWidgets(context)
            // The note that the server kept an edit as a copy stays up after the run that first met it.
            store.update { it.copy(lastRun = System.currentTimeMillis(), lastSent = sent, lastError = if (!refusedBefore && it.replaceRefused) it.lastError else "") }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            store.update { it.copy(lastRun = System.currentTimeMillis(), lastSent = sent, lastError = explain(e)) }
            if (e.status >= 500) Result.retry() else Result.failure()
        } catch (e: IOException) {
            store.update { it.copy(lastSent = sent, lastError = "The server could not be reached; backup tries again later") }
            Result.retry()
        } finally {
            client.close()
            store.progress.value = BackupProgress()
            CurodavNotify.cancel(context, 7101)
        }
    }

    private fun show(progress: BackupProgress) {
        store.progress.value = progress
        CurodavNotify.show(applicationContext, 7101, Backup.notification(applicationContext, progress), "captures-backup", R.drawable.ic_notification, "Curodav Captures")
    }

    /**
     * The upload asked for by hand: exactly the items in [list], hashed as they are read, through the same resumable path. A phone item
     * also leaves its hash in backup's memory, so its "not backed up" mark goes. The list is removed when the run ends, unless it is retried.
     */
    private suspend fun uploadList(list: File): Result {
        val context = applicationContext
        val items = if (list.isFile) Logic.parseUploads(list.readText()) else emptyList()
        if (items.isEmpty()) { list.delete(); return Result.success() }
        val connection = ConnectionStore(context).load() ?: run {
            store.uploaded.value = UploadResult(0, items.size, "Connect to your server first"); list.delete(); return Result.failure()
        }
        Backup.channels(context)
        val described = items.mapNotNull { u -> Local.describe(context, u.uri)?.takeIf { it.second > 0 }?.let { Triple(u, it.first, it.second) } }
        val client = CurodavClient(connection)
        var sent = 0
        var left = described
        var retry = false
        try {
            show(BackupProgress(true, left.size, left.sumOf { it.third }, 0, left.firstOrNull()?.second.orEmpty()))
            runCatching { setForeground(Backup.foreground(context, store.progress.value)) }
            for ((upload, name, size) in described) {
                if (isStopped) { retry = true; break }
                val hash = Local.sha256(context, upload.uri)
                if (hash != null) {
                    if (upload.hashKey.isNotEmpty()) store.update { it.copy(hashes = it.hashes + (upload.hashKey to hash)) }
                    if (hash in store.flow.value.onServer || send(client, name, size, hash) { Local.open(context, upload.uri) } != null) {
                        sent++
                        store.update { it.copy(onServer = it.onServer + hash) }
                        Backup.forget(context, upload.uri)
                    }
                }
                left = left.drop(1)
                show(BackupProgress(true, left.size, left.sumOf { it.third }, sent, left.firstOrNull()?.second.orEmpty()))
            }
            if (!retry) store.uploaded.value = UploadResult(sent, items.size)
            if (sent > 0) refreshWidgets(context)
            return Result.success()
        } catch (e: CancellationException) {
            retry = true
            throw e
        } catch (e: ApiException) {
            store.uploaded.value = UploadResult(sent, items.size, explain(e))
            return if (e.status >= 500) Result.retry().also { retry = true } else Result.failure()
        } catch (e: IOException) {
            retry = true
            return Result.retry()
        } finally {
            client.close()
            store.progress.value = BackupProgress()
            CurodavNotify.cancel(context, 7101)
            if (!retry) list.delete()
        }
    }

    /**
     * Sends one file read through [open]; the answer is the server's uid, or null when it could not be read (it is tried again next
     * time). With [replaces] the file takes that item's place; when the server cannot (older, or the edit is already another item),
     * it is kept as a copy instead and the user is told once.
     */
    private suspend fun send(client: CurodavClient, name: String, size: Long, hash: String, replaces: String = "", open: () -> InputStream?): String? {
        val started = client.startCaptureUpload(name, size, hash)
        if (started.duplicate.isNotEmpty()) return started.duplicate
        var at = started.received
        var tries = 0
        while (at < size) {
            if (isStopped) return null
            val input = open() ?: return null
            try {
                input.use { stream ->
                    skipFully(stream, at)
                    val buffer = ByteArray(Backup.CHUNK)
                    while (at < size) {
                        if (isStopped) return null
                        val n = readFully(stream, buffer)
                        if (n <= 0) return null
                        at = client.sendCaptureChunk(started.id, at, if (n == buffer.size) buffer else buffer.copyOf(n))
                    }
                }
            } catch (offset: UploadOffset) {
                // The server holds a different amount: read again from there.
                if (++tries > 3) return null
                at = offset.received
            }
        }
        if (replaces.isNotEmpty()) {
            try {
                return client.finishCaptureUpload(started.id, replaces).uid
            } catch (e: ApiException) {
                if (e.status != 404 && e.status != 422 && e.status != 400) throw e
                if (!store.flow.value.replaceRefused) store.update {
                    it.copy(replaceRefused = true, lastError = "Your server could not replace an edited picture, so it keeps both; update the server to replace edits")
                }
            }
        }
        return client.finishCaptureUpload(started.id).uid
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var left = bytes
        while (left > 0) {
            val n = stream.skip(left)
            if (n <= 0) { if (stream.read() < 0) return; left-- } else left -= n
        }
    }

    private fun readFully(stream: InputStream, buffer: ByteArray): Int {
        var filled = 0
        while (filled < buffer.size) {
            val n = stream.read(buffer, filled, buffer.size - filled)
            if (n < 0) break
            filled += n
        }
        return filled
    }

    private fun explain(e: ApiException) = when (e.status) {
        401 -> "The server no longer accepts this phone's token; connect again"
        403 -> "This token may not add pictures: make a new code in Curodav, Settings, Connections"
        413 -> "The server refused a file as too large"
        else -> "The server answered ${e.status}"
    }
}
