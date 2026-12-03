package org.curodav.mini.files

import android.content.Context
import android.net.ConnectivityManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.curodav.sdk.ApiException
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.Conflict
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.FileItem

/**
 * A file change made on the phone that the server does not have yet. [path] is what it works on (the parent folder for a new
 * folder or an upload), [arg] the name or the destination, [staged] the copy of an uploaded file kept in the app until it is sent.
 */
@Serializable
data class FileOp(val id: String, val kind: String, val path: String, val arg: String = "", val staged: String = "", val mime: String = "", val size: Long = 0, val problem: String = "", val itemType: String = "") {
    companion object { const val MKDIR = "mkdir"; const val UPLOAD = "upload"; const val RENAME = "rename"; const val MOVE = "move"; const val DELETE = "delete" }

    /** What the Changes waiting list shows. */
    val title get() = when (kind) {
        MKDIR -> "New folder $arg"; UPLOAD -> "Upload $arg"; RENAME -> "Rename ${path.substringAfterLast('/')} to $arg"
        MOVE -> "Move ${path.substringAfterLast('/')} to ${arg.substringAfterLast('/')}"; else -> "Delete ${path.substringAfterLast('/')}"
    }
}

/** The pure rules: how waiting changes show over a folder listing read from the server. */
object FileOps {
    fun parent(path: String) = path.substringBeforeLast('/', "Home")
    private fun join(folder: String, name: String) = "$folder/$name"

    private fun retarget(item: FileItem, path: String) = item.copy(path = path, name = path.substringAfterLast('/'))

    /** The listing of [folder] as it will look once the waiting changes have been sent. */
    fun overlay(folder: String, items: List<FileItem>, ops: List<FileOp>): List<FileItem> {
        if (ops.none { it.problem.isEmpty() }) return items
        val here = LinkedHashMap<String, FileItem>().also { m -> items.forEach { m[it.path] = it } }
        ops.filter { it.problem.isEmpty() }.forEach { op ->
            when (op.kind) {
                FileOp.MKDIR -> if (op.path == folder && join(folder, op.arg) !in here) here[join(folder, op.arg)] = FileItem(op.arg, join(folder, op.arg), "folder", can_change = true)
                FileOp.UPLOAD -> if (op.path == folder) { var name = op.arg; var n = 1
                    while (join(folder, name) in here) name = op.arg.substringBeforeLast('.', op.arg).let { stem -> val ext = op.arg.substring(stem.length); "$stem (${++n})$ext" }
                    here[join(folder, name)] = FileItem(name, join(folder, name), "file", op.size, can_change = true) }
                FileOp.DELETE -> here.remove(op.path)
                FileOp.RENAME -> here.remove(op.path)?.let { val to = join(parent(op.path), op.arg); here[to] = retarget(it, to) }
                FileOp.MOVE -> {
                    val moved = here.remove(op.path)
                    if (op.arg == folder) {
                        // Moved here from another folder: the listing of this one does not hold it, so it is built from what the change recorded.
                        val name = op.path.substringAfterLast('/')
                        val item = moved ?: items.firstOrNull { it.path == op.path } ?: FileItem(name, op.path, op.itemType.ifEmpty { "file" }, op.size, can_change = true)
                        here[join(folder, name)] = retarget(item, join(folder, name))
                    }
                }
            }
        }
        return here.values.toList()
    }
}

/** What the queue needs of the server. */
interface FileServer {
    suspend fun newFolder(parent: String, name: String)
    suspend fun rename(path: String, name: String)
    suspend fun move(path: String, to: String)
    suspend fun delete(path: String)
    suspend fun upload(folder: String, name: String, bytes: ByteArray, mime: String)
}

fun CurodavClient.asFileServer() = object : FileServer {
    override suspend fun newFolder(parent: String, name: String) { this@asFileServer.newFolder(parent, name) }
    override suspend fun rename(path: String, name: String) { this@asFileServer.rename(path, name) }
    override suspend fun move(path: String, to: String) { this@asFileServer.move(path, to) }
    override suspend fun delete(path: String) { this@asFileServer.delete(path) }
    override suspend fun upload(folder: String, name: String, bytes: ByteArray, mime: String) { this@asFileServer.upload(folder, name, bytes, mime, Conflict.KeepBoth) }
}

/** The file queue of the phone, in `dir`, with the copies of waiting uploads in `dir/staged`. */
class FileQueue(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(FileOp.serializer())
    private val file = File(dir, "ops.json")
    private val staging = File(dir, "staged")
    private val state = MutableStateFlow(runCatching { json.decodeFromString(serializer, file.readText()) }.getOrDefault(emptyList()))
    val ops = state.asStateFlow()
    private val lock = Mutex()

    @Synchronized private fun change(edit: (List<FileOp>) -> List<FileOp>) {
        val next = edit(state.value)
        dir.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(serializer, next))
        part.renameTo(file)
        state.value = next
    }

    fun id() = UUID.randomUUID().toString()

    @Synchronized fun add(op: FileOp) = change { it + op }

    /** Keeps a copy of an upload in the app until it is sent. */
    fun addUpload(folder: String, name: String, bytes: ByteArray, mime: String) {
        staging.mkdirs()
        val staged = id()
        File(staging, staged).writeBytes(bytes)
        add(FileOp(id(), FileOp.UPLOAD, folder, name, staged, mime, bytes.size.toLong()))
    }

    @Synchronized fun discard(id: String) = change { list ->
        list.firstOrNull { it.id == id }?.let { if (it.staged.isNotEmpty()) File(staging, it.staged).delete() }
        list.filter { it.id != id }
    }

    @Synchronized fun retry(id: String) = change { list -> list.map { if (it.id == id) it.copy(problem = "") else it } }

    @Synchronized fun clear() { change { emptyList() }; staging.deleteRecursively() }

    @Synchronized private fun done(op: FileOp) = change { list -> list.filter { it.id != op.id }.also { if (op.staged.isNotEmpty()) File(staging, op.staged).delete() } }
    @Synchronized private fun refused(op: FileOp, why: String) = change { list -> list.map { if (it.id == op.id) it.copy(problem = why) else it } }
    @Synchronized private fun next(skipUploads: Boolean) = state.value.firstOrNull { it.problem.isEmpty() && !(skipUploads && it.kind == FileOp.UPLOAD) }

    /**
     * Sends what waits, oldest first. An upload that finds its name taken is kept next to the other (nothing is overwritten);
     * a change to something that is gone is kept with the reason. No network or a server error ends the run with the rest waiting.
     * Uploads wait for [uploads] to say yes (Wi-Fi), the other changes are sent at once. Returns how many were sent.
     */
    suspend fun send(server: FileServer, uploads: () -> Boolean = { true }): Int = lock.withLock {
        var sent = 0
        while (true) {
            val op = next(!uploads()) ?: break
            try {
                when (op.kind) {
                    FileOp.MKDIR -> try { server.newFolder(op.path, op.arg) } catch (e: ApiException) { if (e.status != 409) throw e }  // already there
                    FileOp.RENAME -> server.rename(op.path, op.arg)
                    FileOp.MOVE -> server.move(op.path, op.arg)
                    FileOp.DELETE -> try { server.delete(op.path) } catch (e: ApiException) { if (e.status != 404) throw e }  // already gone
                    FileOp.UPLOAD -> server.upload(op.path, op.arg, File(staging, op.staged).readBytes(), op.mime.ifEmpty { "application/octet-stream" })
                }
                done(op)
                sent++
            } catch (e: ApiException) {
                if (e.status == 401 || e.status >= 500) throw e
                refused(op, if (e.status == 404) "No longer on the server" else if (e.status == 409) "That name is taken on the server" else "The server refused the change")
            } catch (e: java.io.FileNotFoundException) {
                refused(op, "The copy of the file is gone from this phone")
            }
        }
        sent
    }
}

/** The one queue of the app. */
object FilePending {
    @Volatile private var kept: FileQueue? = null
    fun queue(context: Context) = kept ?: synchronized(this) { kept ?: FileQueue(File(context.applicationContext.filesDir, "files-queue")).also { kept = it } }
    fun metered(context: Context) = (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
}

/** Sends the waiting file changes once there is a connection, also with the app closed; uploads wait for Wi-Fi unless the setting says otherwise. */
class SendFilesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val connection = ConnectionStore(applicationContext).load() ?: return Result.success()
        val client = CurodavClient(connection)
        val queue = FilePending.queue(applicationContext)
        return try {
            val onMobile = SettingsStore(applicationContext).flow.value.uploadOnMobile
            queue.send(client.asFileServer(), uploads = { onMobile || !FilePending.metered(applicationContext) })
            if (queue.ops.value.any { it.problem.isEmpty() }) Result.retry() else Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is IOException || e is ApiException) Result.retry() else Result.failure()
        } finally {
            client.close()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val work = OneTimeWorkRequestBuilder<SendFilesWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(context).enqueueUniqueWork("send-files", ExistingWorkPolicy.APPEND_OR_REPLACE, work)
        }
    }
}
