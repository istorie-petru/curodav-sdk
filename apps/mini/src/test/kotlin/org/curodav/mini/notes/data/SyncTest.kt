package org.curodav.mini.notes.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.curodav.sdk.DuplicateSource
import org.curodav.sdk.NoteBody
import org.curodav.sdk.NoteMeta
import org.curodav.sdk.NotebookIndex
import org.curodav.sdk.NotebookLibrary
import org.curodav.sdk.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun blocks(text: String) = Json.parseToJsonElement("""[{"type":"paragraph","data":{"text":${Json.encodeToString(kotlinx.serialization.serializer<String>(), text)}}}]""").jsonArray

/** A pretend server keeping notes in memory. */
private class Pretend : NotebookServer {
    val notes = LinkedHashMap<String, Pair<NoteMeta, JsonArray>>()
    val sent = mutableListOf<JsonObject>()
    var revision = 0
    var online = true
    var during: (() -> Unit)? = null
    var answer: ((JsonArray) -> JsonArray) = { it }
    private fun check() { if (!online) throw java.io.IOException("offline") }
    override suspend fun index(): NotebookIndex { check(); return NotebookIndex(notes.values.map { it.first }) }
    override suspend fun bodies(uids: List<String>) = uids.mapNotNull { u -> notes[u]?.let { NoteBody(u, it.first.updated_at, it.second) } }
    override suspend fun library() = NotebookLibrary(sources = listOf(Source("s1", title = "One", publisher = "P")))
    override suspend fun save(uid: String, changes: JsonObject): NoteBody {
        check(); sent.add(changes); during?.invoke(); during = null
        val old = notes[uid]
        val text = answer(changes["blocks"]?.jsonArray ?: old?.second ?: JsonArray(emptyList()))
        val title = changes["title"]?.jsonPrimitive?.content ?: old?.first?.title.orEmpty()
        val rev = "r${++revision}"
        notes[uid] = NoteMeta(uid, title, updated_at = rev) to text
        return NoteBody(uid, rev, text)
    }
    override suspend fun sources(uid: String, sources: List<String>) { check() }
    override suspend fun saveSource(uid: String, fields: JsonObject, allowDuplicate: Boolean) { check(); if (!allowDuplicate && uid == "twin") throw DuplicateSource("s1") }
    override suspend fun saveEntry(uid: String, changes: JsonObject) { check() }
    override suspend fun upload(bytes: ByteArray): String { check(); return "/notebook/images/abc" }
}

class SyncTest {
    private fun folder() = File.createTempFile("notes", "").also { it.delete() }

    @Test
    fun aNoteWrittenOfflineSurvivesRestartAndIsSentOnce() = runTest {
        val dir = folder()
        val server = Pretend().apply { online = false }
        var store = NoteStore(dir)
        val note = store.create(NoteMeta("", "New", created_at = "1"), blocks("words"))
        runCatching { Sync(store, File(dir, "pictures")).run(server) }
        store = NoteStore(dir)
        assertEquals("words", Blocks.text(store.note(note.uid)!!.blocks))
        server.online = true
        val sync = Sync(store, File(dir, "pictures"))
        sync.run(server)
        sync.run(server)
        assertEquals(1, server.sent.size)
        assertTrue(store.snapshot.value.unsent().isEmpty())
    }

    @Test
    fun typingDuringASendIsKeptAndSentNext() = runTest {
        val dir = folder()
        val server = Pretend()
        val store = NoteStore(dir)
        val uid = store.create(NoteMeta("", "T"), blocks("one")).uid
        val sync = Sync(store, dir)
        server.during = { store.update(uid) { it.change("blocks") { copy(blocks = blocks("two")) } } }
        sync.send(server)
        assertEquals("two", Blocks.text(store.note(uid)!!.blocks))
        sync.send(server)
        assertEquals("two", Blocks.text(server.notes[uid]!!.second))
        assertEquals("r1", server.sent.last()["base"]!!.jsonPrimitive.content)
    }

    @Test
    fun theServersTextIsTakenOnlyWhenNothingIsUnsent() = runTest {
        val dir = folder()
        val server = Pretend()
        server.notes["a"] = NoteMeta("a", "A", updated_at = "r0") to blocks("server")
        server.notes["b"] = NoteMeta("b", "B", updated_at = "r0") to blocks("server")
        val store = NoteStore(dir)
        val sync = Sync(store, dir)
        sync.run(server)
        store.update("a") { it.change("blocks") { copy(blocks = blocks("mine")) } }
        server.notes["b"] = NoteMeta("b", "B", updated_at = "r9") to blocks("changed")
        sync.run(server)
        assertEquals("mine", Blocks.text(server.notes["a"]!!.second))
        assertEquals("changed", Blocks.text(store.note("b")!!.blocks))
        server.notes.remove("b")
        store.update("a") { it.change("blocks") { copy(blocks = blocks("again")) } }
        sync.run(server)
        assertEquals(null, store.note("b"))
    }

    @Test
    fun aNoteDeletedOnTheWebWithUnsentTextComesBackWhole() = runTest {
        val dir = folder()
        val server = Pretend()
        server.notes["a"] = NoteMeta("a", "A", updated_at = "r0") to blocks("server")
        val store = NoteStore(dir)
        val sync = Sync(store, dir)
        sync.run(server)
        store.update("a") { it.change("blocks") { copy(blocks = blocks("mine")) } }
        server.notes.clear()
        sync.run(server)
        assertEquals("A", server.notes["a"]!!.first.title)
        assertEquals("mine", Blocks.text(store.note("a")!!.blocks))
    }

    @Test
    fun aPictureAddedOfflineIsSentAndRenamed() = runTest {
        val dir = folder()
        val pictures = File(dir, "pictures").apply { mkdirs() }
        File(pictures, "local-1").writeText("bytes")
        val server = Pretend()
        val store = NoteStore(dir)
        val uid = store.create(NoteMeta("", "P"), JsonArray(listOf(Blocks.picture("/notebook/images/local-1")))).uid
        Sync(store, pictures).send(server)
        assertTrue("/notebook/images/abc" in server.notes[uid]!!.second.toString())
        assertTrue(File(pictures, "abc").exists())
    }

    @Test
    fun sourceEditsShowAtOnceAndADuplicateWaitsForTheUser() = runTest {
        val dir = folder()
        val server = Pretend()
        val store = NoteStore(dir)
        store.takeLibrary(server.library())
        store.edit("source", "s1", buildJsonObject { put("title", "Changed") })
        store.edit("source", "twin", buildJsonObject { put("title", "One") })
        assertEquals(listOf("Changed" to "P", "One" to ""), store.library().sources.map { it.title to it.publisher })
        Sync(store, dir).send(server)
        val left = store.snapshot.value.edits.single()
        assertEquals("twin" to "s1", left.uid to left.duplicateOf)
    }

    @Test
    fun finishedCitationsAreTakenWithoutTouchingNewerText() {
        val waiting = """a<sup class="cdx-footnote-ref" data-note-id="n1" data-note="" data-cite="{}"></sup> new words"""
        val done = """a<sup class="cdx-footnote-ref" data-note-id="n1" data-note="Pop, Rivers, 4." data-footnote-kind="page_citation"></sup>"""
        val patched = Blocks.patchCitations(blocks(waiting), blocks(done))
        val text = patched[0].jsonObject["data"]!!.jsonObject["text"]!!.jsonPrimitive.content
        assertTrue("Pop, Rivers" in text && text.endsWith(" new words") && "data-cite" !in text)
        assertTrue("Pop, Rivers, 4." in Blocks.text(patched))
        assertEquals("# T\n\na[^1] new words\n\n[^1]: Pop, Rivers, 4.\n", Blocks.markdown("T", patched))
    }

    @Test
    fun weeksFollowTheIsoCalendar() {
        assertEquals("2026-48", Weeks.key(LocalDate.of(2026, 11, 29)))
        assertEquals("2020-53", Weeks.key(LocalDate.of(2021, 1, 1)))
        assertEquals(53, Weeks.count(2026))
        assertEquals(LocalDate.of(2026, 11, 23), Weeks.monday(2026, 48))
        assertTrue(Search.matches(Search.fold("Știința veche"), Search.words("stiinta")))
        assertEquals(2, Blocks.paragraphs("a <b>\n\nsee https://x.org/y").size)
    }
}
