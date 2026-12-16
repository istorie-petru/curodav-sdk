package org.curodav.sound.music

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.Play
import org.curodav.sdk.Playlists
import org.curodav.sdk.Track
import org.curodav.sdk.sendPlays

/** The player's own settings and the queue it resumes. */
@Serializable
data class PlayerSettings(
    val replayGain: Boolean = true, val equalizer: Boolean = false, val bands: List<Float> = Bands.flat,
    val queue: List<String> = emptyList(), val index: Int = 0, val position: Long = 0,
    /** Every song of the playlists is kept on the phone, fetched on Wi-Fi. */
    val keepPlaylists: Boolean = false,
)

/** What music the phone keeps: the track index, the playlists, downloaded files, unsent plays and the player's settings. */
class MusicStore private constructor(context: Context) {
    private val folder = File(context.filesDir, "music")
    private val app = context.applicationContext
    /** Downloaded songs live in the place chosen under Settings, Downloads and storage (phone or SD card). */
    private fun songsDir() = File(org.curodav.design.CurodavStorage.place(app).root, "music/files").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }
    private val sending = Mutex()

    private fun <T> read(name: String, serializer: KSerializer<T>, fallback: T): T =
        runCatching { json.decodeFromString(serializer, File(folder, name).readText()) }.getOrDefault(fallback)

    private fun <T> write(name: String, serializer: KSerializer<T>, value: T) {
        folder.mkdirs()
        val part = File(folder, "$name.part")
        part.writeText(json.encodeToString(serializer, value))
        part.renameTo(File(folder, name))
    }

    @Volatile var tracks: List<Track> = read("tracks.json", ListSerializer(Track.serializer()), emptyList())
        private set
    @Volatile var playlists: Playlists = read("playlists.json", Playlists.serializer(), Playlists())
        private set

    /** Artists with a picture of their own, each with the picture's time, so their circles show it without a connection too. */
    @Volatile var artistPictures: Map<String, Long> = read("artists.json", MapSerializer(String.serializer(), Long.serializer()), emptyMap())
        private set

    @Synchronized fun keepArtistPictures(next: Map<String, Long>) {
        if (next == artistPictures) return
        artistPictures = next; write("artists.json", MapSerializer(String.serializer(), Long.serializer()), next)
    }

    @Synchronized fun keepTracks(next: List<Track>) { tracks = next; write("tracks.json", ListSerializer(Track.serializer()), next) }
    @Synchronized fun keepPlaylists(next: Playlists) { playlists = next; write("playlists.json", Playlists.serializer(), next) }

    @Synchronized fun settings(): PlayerSettings = read("player.json", PlayerSettings.serializer(), PlayerSettings())
    @Synchronized fun change(change: (PlayerSettings) -> PlayerSettings): PlayerSettings = change(settings()).also { write("player.json", PlayerSettings.serializer(), it) }

    /** Where a downloaded track is kept. */
    fun file(track: Track): File = fileFor(track.path)

    private fun fileFor(path: String): File = File(songsDir(), nameFor(path))

    private val names = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun nameFor(path: String): String = names.getOrPut(path) {
        val name = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }
        "$name.${path.substringAfterLast('.', "audio").lowercase().filter { it.isLetterOrDigit() }}"
    }

    /**
     * The names of the songs kept on the phone, read with one look at the folder (off the main thread, by [rescanKept]),
     * so pages ask [kept] from memory instead of touching the disk once per song.
     */
    @Volatile private var keptNames: Set<String>? = null

    fun kept(track: Track): Boolean = keptNames?.let { nameFor(track.path) in it } ?: file(track).exists()

    /** Reads the downloads folder again: when the app opens, after downloads finish, after songs are removed or moved. */
    fun rescanKept() { keptNames = songsDir().list()?.toHashSet().orEmpty() }

    /** Songs renamed or moved on the server (old path to present path): their downloads and the resumed queue follow. */
    @Synchronized fun follow(moved: Map<String, String>) {
        if (moved.isEmpty()) return
        for ((old, new) in moved) {
            val from = fileFor(old)
            val to = fileFor(new)
            if (from.exists() && !to.exists()) from.renameTo(to)
        }
        rescanKept()
        val queue = settings().queue
        if (queue.any { it in moved }) change { it.copy(queue = queue.map { path -> moved[path] ?: path }) }
    }

    fun downloadedBytes() = songsDir().listFiles().orEmpty().sumOf { it.length() }

    @Synchronized fun addPlay(play: Play) = write("plays.json", ListSerializer(Play.serializer()), unsent() + play)
    @Synchronized private fun unsent() = read("plays.json", ListSerializer(Play.serializer()), emptyList())
    @Synchronized private fun sent(ids: Set<String>) = write("plays.json", ListSerializer(Play.serializer()), unsent().filterNot { it.uid in ids })

    /** Sends waiting plays; without a connection they stay for next time. */
    suspend fun sendPlays(client: CurodavClient) = sending.withLock {
        while (true) {
            val batch = unsent().take(500)
            if (batch.isEmpty()) break
            client.sendPlays(batch)
            sent(batch.map { it.uid }.toSet())
        }
    }

    fun clear() { folder.deleteRecursively(); tracks = emptyList(); playlists = Playlists(); artistPictures = emptyMap() }

    companion object {
        @Volatile private var one: MusicStore? = null
        fun get(context: Context): MusicStore = one ?: synchronized(this) { one ?: MusicStore(context.applicationContext).also { one = it } }
    }
}
