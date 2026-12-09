package org.curodav.captures.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.InputStream
import java.security.MessageDigest

/** The phone's own pictures and videos, read from MediaStore. Nothing here talks to the server. */
object Local {
    /** The permissions that let the app see the phone's pictures and videos, and their places. */
    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION)
        Build.VERSION.SDK_INT >= 29 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.ACCESS_MEDIA_LOCATION)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    /** Whether the app may read the phone's pictures at all (the place permission is asked with it, but not required). */
    fun allowed(context: Context): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        return needed.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    /** Every picture and video on the phone, newest first. */
    fun media(context: Context): List<LocalMedia> {
        if (!allowed(context)) return emptyList()
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Files.getContentUri("external")
        val columns = arrayOf(
            MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.BUCKET_ID, MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DURATION,
        )
        val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        // RAW files Android does not count as pictures (CR3 on older phones) are listed by their extension too.
        val rawNames = Logic.RAW_EXTENSIONS.joinToString(" OR ") { "LOWER(${MediaStore.Files.FileColumns.DISPLAY_NAME}) LIKE '%.$it'" }
        val where = "(${MediaStore.Files.FileColumns.MEDIA_TYPE} IN ($image, $video) OR " +
            "(${MediaStore.Files.FileColumns.MEDIA_TYPE} = ${MediaStore.Files.FileColumns.MEDIA_TYPE_NONE} AND ($rawNames))) AND ${MediaStore.Files.FileColumns.SIZE} > 0"
        val out = mutableListOf<LocalMedia>()
        context.contentResolver.query(collection, columns, where, null, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")?.use { c ->
            val id = c.getColumnIndexOrThrow(columns[0]); val name = c.getColumnIndexOrThrow(columns[1]); val type = c.getColumnIndexOrThrow(columns[2])
            val size = c.getColumnIndexOrThrow(columns[3]); val modified = c.getColumnIndexOrThrow(columns[4]); val mime = c.getColumnIndexOrThrow(columns[5])
            val width = c.getColumnIndexOrThrow(columns[6]); val height = c.getColumnIndexOrThrow(columns[7]); val bucket = c.getColumnIndexOrThrow(columns[8])
            val bucketName = c.getColumnIndexOrThrow(columns[9]); val taken = c.getColumnIndexOrThrow(columns[10]); val duration = c.getColumnIndexOrThrow(columns[11])
            while (c.moveToNext()) {
                val isVideo = c.getInt(type) == video
                val rowId = c.getLong(id)
                val base = when (c.getInt(type)) {
                    video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    else -> collection
                }
                val changed = c.getLong(modified) * 1000
                out += LocalMedia(
                    rowId, ContentUris.withAppendedId(base, rowId).toString(), c.getString(name).orEmpty(), c.getString(bucketName).orEmpty().ifBlank { "Phone" },
                    c.getString(bucket).orEmpty(), c.getLong(size), changed, c.getLong(taken).takeIf { it > 0 } ?: changed, isVideo,
                    c.getInt(width), c.getInt(height), if (isVideo) c.getLong(duration) else 0, c.getString(mime).orEmpty(),
                )
            }
        }
        return out.sortedByDescending { it.taken }
    }

    /** The phone's folders, the largest first. */
    fun folders(media: List<LocalMedia>): List<LocalFolder> =
        media.groupBy { it.bucketId }.map { (id, items) -> LocalFolder(id, items.first().bucket, items.size, items.sumOf { it.size }) }.sortedByDescending { it.count }

    /**
     * The file's bytes as taken: with the place still in it when the app may see places (Android 10 and later hide it otherwise).
     * The server keeps the original; its smaller copies never carry the place.
     */
    fun open(context: Context, item: LocalMedia): InputStream? = open(context, item.uri)

    /** Any address an upload may hold: a MediaStore picture (read as taken, as above), a picked or shared item, or a file the app copied. */
    fun open(context: Context, address: String): InputStream? {
        var uri = Uri.parse(address)
        if (Build.VERSION.SDK_INT >= 29 && uri.authority == MediaStore.AUTHORITY && uri.path.orEmpty().contains("/images/") &&
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            uri = runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
        }
        return runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
    }

    /** A file's name and size, from the file itself or from what its app says of it; null when neither is known. */
    fun describe(context: Context, address: String): Pair<String, Long>? {
        val uri = Uri.parse(address)
        if (uri.scheme == "file") return uri.path?.let { java.io.File(it) }?.takeIf { it.isFile }?.let { it.name to it.length() }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val name = c.getString(0).orEmpty().ifBlank { uri.lastPathSegment.orEmpty() }
                val size = if (c.isNull(1)) -1L else c.getLong(1)
                name to size
            }
        }.getOrNull()
    }

    /** The SHA-256 of the file as [open] reads it, the same hash the server keeps. */
    fun sha256(context: Context, item: LocalMedia): String? = sha256(context, item.uri)

    fun sha256(context: Context, address: String): String? = open(context, address)?.use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1 shl 16)
        while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Asks Android to delete these phone copies (Android 11 and later show their own confirmation). Never touches the server.
     * Returns the request to launch, or null when the phone deletes without asking (older Android, where the app deletes itself).
     */
    /**
     * Moves these phone copies to Android's own trash (Android 11 and later), where the Photos or Files app can restore them for 30 days;
     * Android shows its own confirmation. Null on older Android, which has no trash: there nothing is offered.
     */
    fun trashRequest(context: Context, items: List<LocalMedia>): android.app.PendingIntent? =
        if (Build.VERSION.SDK_INT >= 30) MediaStore.createTrashRequest(context.contentResolver, items.map { Uri.parse(it.uri) }, true) else null

    /** Whether this phone has a trash to move copies to. */
    val hasTrash get() = Build.VERSION.SDK_INT >= 30

    fun deleteRequest(context: Context, items: List<LocalMedia>): android.app.PendingIntent? {
        val uris = items.map { Uri.parse(it.uri) }
        if (Build.VERSION.SDK_INT >= 30) return MediaStore.createDeleteRequest(context.contentResolver, uris)
        uris.forEach { runCatching { context.contentResolver.delete(it, null, null) } }
        return null
    }
}
