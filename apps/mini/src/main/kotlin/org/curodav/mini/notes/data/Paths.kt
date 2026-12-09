package org.curodav.mini.notes.data

import org.curodav.sdk.NoteMeta

/**
 * Where the server keeps a note as a Markdown file, by the server's own rule (webapp notes_files.home and files_tree.safe_name):
 * `Collections/Notes/<space>/<first tag by name>/<title>.md`, `Unfiled` without a space, `Journal/<year>` for a week's page.
 * A file the server had to name "Title (2).md" is still found by its folder and title.
 */
object Paths {
    const val ROOT = "Collections/Notes"
    const val UNFILED = "Unfiled"
    const val JOURNAL = "Journal"
    private const val BAD = "/\\\u0000:*?\"<>|"
    private const val LIMIT = 120
    private val copy = Regex(" \\(\\d+\\)$")

    fun safe(text: String, fallback: String = "Untitled"): String {
        val clean = text.map { if (it in BAD || it.code < 32) '-' else it }.joinToString("").trim(' ', '.')
        return clean.ifEmpty { fallback }.take(LIMIT).trimEnd(' ', '.')
    }

    /** The folder a note's file belongs in. */
    fun folder(meta: NoteMeta): String = when {
        meta.journal_week.isNotEmpty() -> "$ROOT/$JOURNAL/${meta.journal_week.take(4)}"
        meta.space.isEmpty() -> "$ROOT/$UNFILED"
        else -> "$ROOT/${safe(meta.space)}" + (meta.tags.minByOrNull { it.lowercase() }?.let { "/" + safe(it) } ?: "")
    }

    /** The folder of a space, or of one of its tags; the empty space is Unfiled. */
    fun folder(space: String, tag: String = ""): String =
        if (space.isEmpty()) "$ROOT/$UNFILED" else "$ROOT/${safe(space)}" + (if (tag.isNotEmpty()) "/" + safe(tag) else "")

    fun fileName(meta: NoteMeta): String = safe(meta.title.ifEmpty { meta.journal_week }) + ".md"

    fun path(meta: NoteMeta): String = folder(meta) + "/" + fileName(meta)

    /** How a folder of the notes reads: "Space", "Space › Tag", "Journal 2026" or "Unfiled"; null outside the notes. */
    fun label(folder: String): String? {
        if (folder != ROOT && !folder.startsWith("$ROOT/")) return null
        val parts = folder.removePrefix(ROOT).trim('/').split('/').filter { it.isNotEmpty() }
        return when {
            parts.isEmpty() -> "Notes"
            parts[0] == JOURNAL -> listOf(JOURNAL, parts.getOrNull(1).orEmpty()).filter { it.isNotEmpty() }.joinToString(" ")
            else -> parts.take(2).joinToString(" › ")
        }
    }

    /** What a folder under the notes stands for, said under its name. */
    fun role(folder: String): String? {
        if (!folder.startsWith("$ROOT/")) return null
        val parts = folder.removePrefix("$ROOT/").split('/')
        return when {
            parts[0] == JOURNAL -> if (parts.size == 1) "The journal, a folder a year" else "Journal pages"
            parts[0] == UNFILED -> "Notes in no space"
            parts.size == 1 -> "Space"
            parts.size == 2 -> "Tag in ${parts[0]}"
            else -> null
        }
    }

    /** The note a Markdown file under the notes is: by its expected path, else by folder and title (a renamed copy "Title (2)"). */
    fun noteAt(path: String, notes: Collection<NoteMeta>): NoteMeta? {
        if (!path.startsWith("$ROOT/") || !path.endsWith(".md", ignoreCase = true)) return null
        notes.firstOrNull { path(it) == path }?.let { return it }
        val folder = path.substringBeforeLast('/')
        val stem = path.substringAfterLast('/').dropLast(3).replace(copy, "")
        return notes.firstOrNull { safe(it.title.ifEmpty { it.journal_week }) == stem && (folder(it) == folder || inSpaceFolder(folder, it)) }
    }

    /** A note may sit in the folder of any of its tags (the server leaves a file the user put there). */
    private fun inSpaceFolder(folder: String, meta: NoteMeta): Boolean =
        meta.space.isNotEmpty() && meta.tags.any { folder(meta.space, it).equals(folder, ignoreCase = true) }
}
