package org.curodav.design

import android.content.Context
import android.os.Environment
import android.os.StatFs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Where an app keeps what it downloads: the phone's own storage or the removable card's folder for the app. Both are the
 * app's private folders, so no permission is asked and the files leave with the app. Apps ask [CurodavStorage.dir] for a
 * folder by name ("music", "books") instead of using filesDir, and the Downloads and storage page moves them when the
 * place changes.
 */

/** One place to keep downloads: its key ("phone", "card"), its name, its app folder and the room on it. */
class CurodavPlace(val key: String, val label: String, val root: File) {
    val total: Long get() = runCatching { StatFs(root.path).totalBytes }.getOrDefault(0L)
    val free: Long get() = runCatching { StatFs(root.path).availableBytes }.getOrDefault(0L)
}

object CurodavStorage {
    /** The phone, and a card when one is in and readable. */
    fun places(context: Context): List<CurodavPlace> {
        val phone = CurodavPlace("phone", "Phone", context.filesDir)
        val card = runCatching {
            context.getExternalFilesDirs(null).drop(1).firstOrNull { it != null && Environment.isExternalStorageRemovable(it) &&
                Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
        }.getOrNull()
        return listOfNotNull(phone, card?.let { CurodavPlace("card", "SD card", it) })
    }

    /**
     * The place downloads go now; the phone when the chosen card is out. Finding the places asks Android for its storage
     * volumes, which is slow, and apps ask for a book's or song's file once per item in their lists, on the main thread too:
     * thousands of asks froze Plack's More and Settings and Sound's player. So the place is found once, and again only when
     * the chosen place changes or its folder is gone (a card taken out).
     */
    fun place(context: Context): CurodavPlace {
        val wanted = CurodavSettingsStore.get(context).location
        known?.takeIf { it.first == wanted && it.second.root.isDirectory }?.let { return it.second }
        // The phone needs no question about cards at all (the freeze dumps of 2026-12-16 stopped in exactly that question).
        if (wanted == "phone") return CurodavPlace("phone", "Phone", context.filesDir).also { known = wanted to it }
        val all = places(context)
        return (all.firstOrNull { it.key == wanted } ?: all.first()).also { known = wanted to it }
    }

    @Volatile private var known: Pair<String, CurodavPlace>? = null
    private val made = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The folder [name] in the chosen place, made if missing. */
    fun dir(context: Context, name: String): File = File(place(context).root, name).also { if (it.path !in made || !it.isDirectory) { it.mkdirs(); made.add(it.path) } }

    /** Whether [bytes] more still leave the free room the person asked to keep. */
    fun hasRoom(context: Context, bytes: Long): Boolean = place(context).free - bytes > CurodavSettingsStore.get(context).keepFreeMb * 1024L * 1024L

    fun size(file: File): Long = if (!file.exists()) 0L else file.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** What the app's [folders] hold in the place in use. */
    fun used(context: Context, folders: List<String>): Long = place(context).let { p -> folders.sumOf { size(File(p.root, it)) } }

    /**
     * Moves the [folders] to the place [to] and then makes it the place in use. A file is copied, checked by size and only
     * then removed from the old place, so a full card or a pulled card leaves the old copy whole. [progress] gets moved and
     * total bytes. Returns null when done, or what went wrong.
     */
    suspend fun move(context: Context, to: String, folders: List<String>, progress: (Long, Long) -> Unit): String? = withContext(Dispatchers.IO) {
        val from = place(context)
        val target = places(context).firstOrNull { it.key == to } ?: return@withContext "That place is not there any more."
        if (target.key == from.key) return@withContext null
        val files = folders.flatMap { f -> File(from.root, f).walkTopDown().filter { it.isFile }.toList() }
        val total = files.sumOf { it.length() }
        if (total > 0 && target.free - total < 64L * 1024 * 1024) return@withContext "There is not enough room there."
        var moved = 0L
        for (file in files) {
            val out = File(target.root, file.relativeTo(from.root).path)
            out.parentFile?.mkdirs()
            val ok = runCatching { file.copyTo(out, overwrite = true); out.length() == file.length() }.getOrDefault(false)
            if (!ok) { out.delete(); return@withContext "Could not copy ${file.name}. Nothing was lost; the rest stays where it was." }
            file.delete()
            moved += out.length()
            progress(moved, total)
        }
        folders.forEach { f -> File(from.root, f).walkBottomUp().filter { it.isDirectory }.forEach { it.delete() } }
        CurodavSettingsStore.update(context) { it.copy(location = target.key) }
        null
    }

    /** The app's cache (pictures, covers, shared files): safe to empty, it fills again when needed. */
    /** Everything this app keeps on the phone outside the cache: its files, databases and settings, plus its folders on an SD card. */
    fun appData(context: Context, folders: List<String>): Long {
        val inside = context.filesDir.parentFile?.let { home -> listOf("files", "databases", "shared_prefs", "no_backup").sumOf { size(File(home, it)) } } ?: size(context.filesDir)
        val p = place(context)
        return inside + if (p.key == "phone") 0L else folders.sumOf { size(File(p.root, it)) }
    }

    fun cacheSize(context: Context): Long = size(context.cacheDir) + (context.externalCacheDir?.let(::size) ?: 0L)

    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
    }
}
