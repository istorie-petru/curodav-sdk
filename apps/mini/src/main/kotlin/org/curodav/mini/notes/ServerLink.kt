package org.curodav.mini.notes

import kotlinx.serialization.json.JsonObject
import org.curodav.mini.notes.data.NotebookServer
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.noteBodies
import org.curodav.sdk.notebookIndex
import org.curodav.sdk.notebookLibrary
import org.curodav.sdk.saveEntry
import org.curodav.sdk.saveNote
import org.curodav.sdk.saveSource
import org.curodav.sdk.setNoteSources
import org.curodav.sdk.uploadNoteImage

/** The sync's view of the server, spoken through the SDK. */
fun server(client: CurodavClient) = object : NotebookServer {
    override suspend fun index() = client.notebookIndex()
    override suspend fun bodies(uids: List<String>) = client.noteBodies(uids)
    override suspend fun library() = client.notebookLibrary()
    override suspend fun save(uid: String, changes: JsonObject) = client.saveNote(uid, changes)
    override suspend fun sources(uid: String, sources: List<String>) = client.setNoteSources(uid, sources)
    override suspend fun saveSource(uid: String, fields: JsonObject, allowDuplicate: Boolean) = client.saveSource(uid, fields, allowDuplicate)
    override suspend fun saveEntry(uid: String, changes: JsonObject) = client.saveEntry(uid, changes)
    override suspend fun upload(bytes: ByteArray) = client.uploadNoteImage(bytes).url
}
