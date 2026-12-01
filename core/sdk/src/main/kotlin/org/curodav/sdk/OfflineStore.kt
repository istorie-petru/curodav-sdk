package org.curodav.sdk

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Device-side cache: the last folder listings (so a folder opens offline) and files the user pinned.
 * The server stays canonical; everything here can be deleted and rebuilt.
 */
class OfflineStore(context: Context) {
    private val root = File(context.filesDir, "offline").apply { mkdirs() }
    private val listings = File(root, "listings").apply { mkdirs() }
    private val pinned = File(root, "pinned").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun key(path: String) = MessageDigest.getInstance("SHA-1").digest(path.toByteArray()).joinToString("") { "%02x".format(it) }

    fun saveListing(path: String, listing: FolderListing) {
        File(listings, key(path)).writeText(json.encodeToString(listing))
    }

    fun loadListing(path: String): FolderListing? =
        runCatching { json.decodeFromString<FolderListing>(File(listings, key(path)).readText()) }.getOrNull()

    private fun pinFile(path: String) = File(pinned, key(path) + "." + path.substringAfterLast('.', "bin"))

    private val meta = File(root, "pinned-meta").apply { mkdirs() }

    fun pin(item: FileItem, bytes: ByteArray) {
        pinFile(item.path).writeBytes(bytes)
        File(meta, key(item.path)).writeText(json.encodeToString(item))
    }
    /** Keeps a file on the device by letting [fill] write it straight to its place. */
    suspend fun pin(item: FileItem, fill: suspend (File) -> Unit) {
        fill(pinFile(item.path))
        File(meta, key(item.path)).writeText(json.encodeToString(item))
    }
    fun unpin(path: String) { pinFile(path).delete(); File(meta, key(path)).delete() }

    /** Everything kept on the device, newest copy first. */
    fun pinnedItems(): List<FileItem> = (meta.listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }
        .mapNotNull { f -> runCatching { json.decodeFromString<FileItem>(f.readText()) }.getOrNull() }
    fun isPinned(path: String) = pinFile(path).exists()
    fun sizeBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    fun pinnedCount(): Int = pinned.listFiles()?.size ?: 0
    fun clear() { listings.listFiles()?.forEach { it.delete() }; pinned.listFiles()?.forEach { it.delete() }; meta.listFiles()?.forEach { it.delete() } }
    fun pinnedFile(path: String): File? = pinFile(path).takeIf { it.exists() }
}
