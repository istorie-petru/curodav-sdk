package org.curodav.mini.notes.data

import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import org.curodav.sdk.ApiException
import org.curodav.sdk.DuplicateSource
import org.curodav.sdk.NoteBody
import org.curodav.sdk.NotebookIndex
import org.curodav.sdk.NotebookLibrary

/** What the sync needs of the server; the app hands it the SDK, tests a pretend one. */
interface NotebookServer {
    suspend fun index(): NotebookIndex
    suspend fun bodies(uids: List<String>): List<NoteBody>
    suspend fun library(): NotebookLibrary
    suspend fun save(uid: String, changes: JsonObject): NoteBody
    suspend fun sources(uid: String, sources: List<String>)
    suspend fun saveSource(uid: String, fields: JsonObject, allowDuplicate: Boolean)
    suspend fun saveEntry(uid: String, changes: JsonObject)
    suspend fun upload(bytes: ByteArray): String
}

/**
 * One queue per note and no second engine: what the phone wrote is sent first, then the server's copy is read. The
 * phone's text always wins; the server keeps what it replaced.
 */
class Sync(private val store: NoteStore, private val pictures: File) {
    private val lock = Mutex()

    /** Sends what is waiting. A refusal stays with its note; a lost connection ends the run and is thrown. */
    suspend fun send(server: NotebookServer) = lock.withLock { sendAll(server) }

    /** Sends, then reads the list, the texts that changed and the library. */
    suspend fun run(server: NotebookServer, progress: (Int, Int) -> Unit = { _, _ -> }) = lock.withLock {
        // What the server holds now tells which unsent notes were deleted there and must come back whole.
        sendAll(server, if (store.snapshot.value.unsent().isEmpty()) null else server.index().notes.map { it.uid }.toSet())
        val wanted = store.takeIndex(server.index())
        var done = 0
        for (part in wanted.chunked(50)) {
            server.bodies(part).forEach(store::takeBody)
            done += part.size
            progress(done, wanted.size)
        }
        store.takeLibrary(server.library())
    }

    private suspend fun sendAll(server: NotebookServer, existing: Set<String>? = null) {
        // Sources and entries go first, so a note that cites a new source finds it there.
        for (edit in store.snapshot.value.edits) {
            if (edit.problem.isNotEmpty()) continue
            try {
                if (edit.kind == "source") server.saveSource(edit.uid, edit.fields, edit.allowDuplicate) else server.saveEntry(edit.uid, edit.fields)
                store.sent(edit)
            } catch (e: DuplicateSource) {
                store.refused(edit, e.message.orEmpty(), e.existing)
            } catch (e: ApiException) {
                if (e.status != 422 && e.status != 404) throw e
                store.refused(edit, "The server did not accept this change")
            }
        }
        for (note in store.snapshot.value.unsent().sortedBy { it.meta.created_at }) {
            try {
                sendNote(server, note.uid, existing)
            } catch (e: ApiException) {
                if (e.status != 422 && e.status != 413) throw e
                store.update(note.uid) { it.copy(problem = "The server did not accept this note") }
            }
        }
    }

    private val local = Regex("/notebook/images/local-[A-Za-z0-9-]+")

    /** Pictures added without a connection are sent, and the note then names them as the server does. */
    private suspend fun sendPictures(server: NotebookServer, uid: String) {
        val note = store.note(uid) ?: return
        val waiting = local.findAll(note.blocks.toString()).map { it.value }.distinct().toList()
        for (path in waiting) {
            val file = File(pictures, path.substringAfterLast('/'))
            if (!file.exists()) continue
            val url = server.upload(file.readBytes())
            file.copyTo(File(pictures, url.substringAfterLast('/')), overwrite = true)
            store.update(uid) { n -> n.copy(blocks = kotlinx.serialization.json.Json.parseToJsonElement(n.blocks.toString().replace(path, url)) as JsonArray, edits = n.edits + 1) }
            file.delete()
        }
    }

    private suspend fun sendNote(server: NotebookServer, uid: String, existing: Set<String>?) {
        if (store.note(uid)?.dirty?.contains("blocks") == true) sendPictures(server, uid)
        val note = store.note(uid) ?: return
        if (note.dirty.isEmpty() && !note.fresh) return
        // A note the server no longer lists comes back whole.
        val gone = !note.fresh && uid !in (existing ?: store.snapshot.value.index.notes.map { it.uid }.toSet())
        val all = note.fresh || gone
        // A text not yet read is never sent: it would replace the real one with nothing.
        val dirty = if (note.loaded) note.dirty else note.dirty - "blocks" - "properties"
        val changes = buildJsonObject {
            if (all || "title" in dirty) put("title", note.meta.title)
            if (all || "note_type" in dirty) put("note_type", note.meta.note_type)
            if (all || "tags" in dirty) put("tags", buildJsonArray { note.meta.tags.forEach { add(it) } })
            if (all && note.meta.pinned || "pinned" in dirty) put("pinned", note.meta.pinned)
            if (all && note.loaded || "blocks" in dirty) { put("blocks", note.blocks); put("base", note.base) }
            if (all && note.properties.isNotEmpty() || "properties" in dirty) put("properties", JsonObject(note.properties.mapValues { JsonPrimitive(it.value) }))
            if (all && note.meta.journal_week.isNotEmpty()) put("journal_week", note.meta.journal_week)
        }
        val answer = if (changes.isNotEmpty()) server.save(uid, changes) else null
        if ("sources" in dirty && answer?.merged_into == null) server.sources(uid, note.sources)
        val sentSources = if ("sources" in dirty) note.sources else null
        val now = store.note(uid) ?: return
        val merged = answer?.merged_into
        if (merged != null) {
            // The journal week already existed: the phone's note becomes that one.
            store.drop(uid)
            store.put(now.copy(meta = now.meta.copy(uid = merged), blocks = answer.blocks, base = answer.revision, dirty = emptySet(), fresh = false, loaded = true))
            return
        }
        val unchanged = now.edits == note.edits
        val sources = sentSources?.takeIf { unchanged } ?: if ("sources" in now.dirty) now.sources else answer?.sources ?: now.sources
        store.put(now.copy(
            // Newer typing keeps its text and only gets the finished citations; untouched text takes the server's.
            blocks = if (answer == null || !note.loaded) now.blocks else if (unchanged) answer.blocks else Blocks.patchCitations(now.blocks, answer.blocks),
            base = answer?.revision ?: now.base,
            meta = now.meta.copy(updated_at = answer?.revision ?: now.meta.updated_at),
            sources = sources, dirty = if (unchanged) emptySet() else now.dirty, fresh = false, problem = "",
        ))
        // The list now holds this note, so a later save does not think it was deleted.
        val index = store.snapshot.value.index
        if (index.notes.none { it.uid == uid }) store.takeListed(store.note(uid)!!.meta)
    }

}
