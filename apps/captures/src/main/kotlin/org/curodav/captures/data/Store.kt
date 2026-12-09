package org.curodav.captures.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What the phone remembers about backup, in one small JSON file: the hash of each phone file already read (so a file is read once),
 * which hashes the server holds, and how the last run went. It holds no pictures.
 */
@Serializable
data class BackupMemory(
    val hashes: Map<String, String> = emptyMap(),
    val onServer: Set<String> = emptySet(),
    val lastRun: Long = 0,
    val lastSent: Int = 0,
    val lastError: String = "",
    /** What backup last sent for each phone item (MediaStore id): its hash and the server's uid, so an edit made later is known as one. */
    val sent: Map<String, Sent> = emptyMap(),
    /** Server items replaced by a phone edit, uid to when: their small copies are fetched again. */
    val replaced: Map<String, Long> = emptyMap(),
    /** The server once refused to replace an edit (an older server); said once, then edits are kept as copies quietly. */
    val replaceRefused: Boolean = false,
)

@Serializable
data class Sent(val hash: String, val uid: String)

/** How a backup run is going, for the card on "On this phone" and the notification. */
data class BackupProgress(val running: Boolean = false, val left: Int = 0, val leftBytes: Long = 0, val sent: Int = 0, val current: String = "")

/** How an upload asked for by hand ended: [sent] of [asked], at [at] (so two equal results still differ). */
data class UploadResult(val sent: Int, val asked: Int, val error: String = "", val at: Long = System.currentTimeMillis())

class BackupStore private constructor(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())
    val flow = state.asStateFlow()
    val progress = MutableStateFlow(BackupProgress())
    /** The last upload by hand that ended, so the app can say so and show the new pictures in Photos. */
    val uploaded = MutableStateFlow<UploadResult?>(null)

    private fun load(): BackupMemory = runCatching { json.decodeFromString(BackupMemory.serializer(), file.readText()) }.getOrDefault(BackupMemory())

    @Synchronized
    fun update(change: (BackupMemory) -> BackupMemory) {
        val next = change(state.value)
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(BackupMemory.serializer(), next))
        if (!part.renameTo(file)) { file.delete(); part.renameTo(file) }
        state.value = next
    }

    /** Forgets hashes of files no longer on the phone, so the file does not grow for ever. */
    fun prune(present: Collection<LocalMedia>) {
        val keys = present.mapTo(HashSet()) { it.hashKey }
        if (state.value.hashes.keys.any { it !in keys }) update { it.copy(hashes = it.hashes.filterKeys { k -> k in keys }) }
    }

    fun clear() = update { BackupMemory() }

    companion object {
        @Volatile private var shared: BackupStore? = null

        /** One store per process: the screen and the backup worker see the same state. */
        fun of(context: Context): BackupStore = shared ?: synchronized(this) {
            shared ?: BackupStore(File(context.applicationContext.filesDir, "captures/backup.json")).also { shared = it }
        }
    }
}
