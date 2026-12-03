package org.curodav.sdk

import kotlinx.serialization.Serializable

@Serializable
data class FileItem(
    val name: String,
    val path: String,
    val type: String,
    val size: Long = 0,
    val modified: String = "",
    val kind: String = "own",
    val can_change: Boolean = false,
) {
    val isFolder get() = type == "folder"
}

@Serializable
data class FolderListing(val path: String = "", val can_add: Boolean = false, val can_add_folder: Boolean? = null, val items: List<FileItem> = emptyList()) {
    /** Folders are made only inside Documents; an older server that does not say lets them be tried wherever files can be added. */
    val canAddFolder get() = can_add_folder ?: can_add
}

@Serializable
data class TrashItem(val id: String, val name: String, val type: String, val size: Long = 0, val deleted: String = "", val origin: String = "") {
    val isFolder get() = type == "folder"
}

@Serializable
data class TrashListing(val items: List<TrashItem> = emptyList())

@Serializable
data class DeleteResult(val trash_id: String = "")

/** What to do when an upload's name is already taken. */
enum class Conflict(val wire: String) { KeepBoth("keep_both"), Replace("replace"), Skip("skip") }
