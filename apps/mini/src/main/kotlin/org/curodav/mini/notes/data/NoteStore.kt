package org.curodav.mini.notes.data

import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.curodav.sdk.Entry
import org.curodav.sdk.NotebookIndex
import org.curodav.sdk.NotebookLibrary
import org.curodav.sdk.NoteBody
import org.curodav.sdk.NoteMeta
import org.curodav.sdk.Source

/** A source or entry edit waiting to be sent: only the changed fields, so other fields changed elsewhere stay. */
@Serializable
data class Edit(val uid: String, val kind: String, val fields: JsonObject, val allowDuplicate: Boolean = false, val duplicateOf: String = "", val problem: String = "")

@Serializable
private data class Pending(val edits: List<Edit> = emptyList(), val sources: Set<String> = emptySet())

/** Everything the phone keeps: every note, the library, and what is still to be sent. Each note is one file. */
data class Snapshot(
    val notes: Map<String, Note> = emptyMap(),
    val index: NotebookIndex = NotebookIndex(),
    val library: NotebookLibrary = NotebookLibrary(),
    val edits: List<Edit> = emptyList(),
) {
    val live get() = notes.values
    fun unsent(): List<Note> = notes.values.filter { it.fresh || it.dirty.isNotEmpty() }
}

class NoteStore(private val folder: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val noteFolder = File(folder, "notes")
    private val state = MutableStateFlow(load())
    val snapshot = state.asStateFlow()

    private fun <T> read(file: File, serializer: KSerializer<T>): T? = runCatching { json.decodeFromString(serializer, file.readText()) }.getOrNull()

    private fun <T> write(file: File, serializer: KSerializer<T>, value: T) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(json.encodeToString(serializer, value))
        // The old file is replaced in one step, so a stop in the middle loses nothing.
        if (!part.renameTo(file)) throw java.io.IOException("Could not keep ${file.name}")
    }

    private fun load(): Snapshot {
        val notes = noteFolder.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { read(it, Note.serializer()) }.associateBy { it.uid }
        return Snapshot(notes, read(File(folder, "index.json"), NotebookIndex.serializer()) ?: NotebookIndex(),
            read(File(folder, "library.json"), NotebookLibrary.serializer()) ?: NotebookLibrary(), read(File(folder, "pending.json"), Pending.serializer())?.edits.orEmpty())
    }

    private fun file(uid: String) = File(noteFolder, "${uid.filter { it.isLetterOrDigit() || it == '-' || it == '_' }}.json")

    fun note(uid: String) = state.value.notes[uid]

    @Synchronized
    fun put(note: Note) {
        write(file(note.uid), Note.serializer(), note)
        state.value = state.value.copy(notes = state.value.notes + (note.uid to note))
    }

    @Synchronized
    fun update(uid: String, change: (Note) -> Note): Note? {
        val old = note(uid) ?: return null
        return change(old).also { put(it) }
    }

    @Synchronized
    fun drop(uid: String) {
        file(uid).delete()
        state.value = state.value.copy(notes = state.value.notes - uid)
    }

    fun create(meta: NoteMeta, blocks: kotlinx.serialization.json.JsonArray, properties: Map<String, String> = emptyMap()): Note {
        val uid = meta.uid.ifEmpty { UUID.randomUUID().toString() }
        return Note(meta.copy(uid = uid), blocks, properties, dirty = setOf("blocks"), fresh = true, edits = 1, loaded = true).also { put(it) }
    }

    /** The server's list taken in; unsent notes keep what the phone says. Returns the notes whose text must be fetched. */
    @Synchronized
    fun takeIndex(index: NotebookIndex): List<String> {
        write(File(folder, "index.json"), NotebookIndex.serializer(), index)
        state.value = state.value.copy(index = index)
        val server = index.notes.associateBy { it.uid }
        // A note gone from the server goes from the phone, unless it holds unsent text.
        state.value.notes.values.filter { it.uid !in server && !it.fresh && it.dirty.isEmpty() }.forEach { drop(it.uid) }
        val wanted = mutableListOf<String>()
        for (meta in index.notes) {
            val mine = note(meta.uid)
            if (mine == null) { put(Note(meta)); wanted.add(meta.uid); continue }
            if (mine.fresh || mine.dirty.isNotEmpty()) {
                if (!mine.loaded) wanted.add(meta.uid)
                continue
            }
            val stale = !mine.loaded || mine.base != meta.updated_at
            // A pin changes no revision, so the list's word on it is always taken.
            if (mine.meta != meta) put(mine.copy(meta = meta))
            if (stale) wanted.add(meta.uid)
        }
        return wanted
    }

    /** Adds a note just sent to the kept list. */
    @Synchronized
    fun takeListed(meta: NoteMeta) {
        val index = state.value.index.copy(notes = state.value.index.notes.filterNot { it.uid == meta.uid } + meta)
        write(File(folder, "index.json"), NotebookIndex.serializer(), index)
        state.value = state.value.copy(index = index)
    }

    @Synchronized
    fun takeBody(body: NoteBody) {
        val mine = note(body.uid) ?: return
        if (mine.fresh || mine.dirty.isNotEmpty() && mine.loaded) return
        // Sources attached here and not yet sent stay.
        val sources = if ("sources" in mine.dirty) mine.sources else body.sources
        val blocks = if ("blocks" in mine.dirty) mine.blocks else body.blocks
        val properties = if ("properties" in mine.dirty) mine.properties else body.properties
        put(mine.copy(blocks = blocks, properties = properties, sources = sources, base = body.revision, loaded = true))
    }

    @Synchronized
    fun takeLibrary(library: NotebookLibrary) {
        write(File(folder, "library.json"), NotebookLibrary.serializer(), library)
        state.value = state.value.copy(library = library)
    }

    private fun keepEdits(edits: List<Edit>) {
        write(File(folder, "pending.json"), Pending.serializer(), Pending(edits))
        state.value = state.value.copy(edits = edits)
    }

    /** Queues a change to a source or an entry; later changes to the same one are joined to it. */
    @Synchronized
    fun edit(kind: String, uid: String, fields: JsonObject, allowDuplicate: Boolean = false) {
        val old = state.value.edits.firstOrNull { it.kind == kind && it.uid == uid }
        val joined = Edit(uid, kind, JsonObject((old?.fields ?: JsonObject(emptyMap())) + fields), allowDuplicate || old?.allowDuplicate == true)
        keepEdits(state.value.edits.filterNot { it === old } + joined)
    }

    /** Takes `sent` off the queue; a change made to it meanwhile stays. */
    @Synchronized
    fun sent(sent: Edit) = keepEdits(state.value.edits.filterNot { it == sent })

    @Synchronized
    fun refused(edit: Edit, problem: String, duplicateOf: String = "") = keepEdits(state.value.edits.map { if (it == edit) it.copy(problem = problem, duplicateOf = duplicateOf) else it })

    @Synchronized
    fun discard(edit: Edit) = keepEdits(state.value.edits.filterNot { it.uid == edit.uid && it.kind == edit.kind })

    /** The library as it will be once the waiting changes are sent, which is what the screens show. */
    fun library(): NotebookLibrary = overlay(state.value)

    @Synchronized
    fun clear() {
        folder.deleteRecursively()
        state.value = Snapshot()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        private fun <T> applied(list: List<T>, edits: List<Edit>, serializer: KSerializer<T>, uid: (T) -> String): List<T> {
            if (edits.isEmpty()) return list
            val byUid = LinkedHashMap<String, T>().apply { list.forEach { put(uid(it), it) } }
            for (e in edits) {
                val base = byUid[e.uid]?.let { json.encodeToJsonElement(serializer, it) as JsonObject } ?: JsonObject(mapOf("uid" to kotlinx.serialization.json.JsonPrimitive(e.uid)))
                runCatching { json.decodeFromJsonElement(serializer, JsonObject(base + e.fields)) }.onSuccess { byUid[e.uid] = it }
            }
            return byUid.values.toList()
        }

        fun overlay(s: Snapshot): NotebookLibrary = s.library.copy(
            sources = applied(s.library.sources, s.edits.filter { it.kind == "source" }, Source.serializer()) { it.uid },
            entries = applied(s.library.entries, s.edits.filter { it.kind == "entry" }, Entry.serializer()) { it.uid },
        )
    }
}
