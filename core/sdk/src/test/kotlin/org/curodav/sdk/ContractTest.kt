package org.curodav.sdk

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Every SDK call against a real server, each app with a token holding only its own scopes. Runs when CURODAV_CONTRACT
 * names the JSON a seeded scratch server wrote (tokens by app, a book and its edition) and CURODAV_CONTRACT_URL its
 * address; the calls write, so never point it at real data.
 */
class ContractTest {
    private val file = System.getenv("CURODAV_CONTRACT")
    private val url = System.getenv("CURODAV_CONTRACT_URL") ?: "http://127.0.0.1:8471"
    private val failures = mutableListOf<String>()

    private fun seed(): JsonObject {
        assumeTrue(file != null)
        return Json.parseToJsonElement(File(file!!).readText()).jsonObject
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun client(app: String) = CurodavClient(Connection(url, seed().text(app)))

    private suspend fun <T> step(name: String, call: suspend () -> T): T? = try {
        call().also { println("ok   $name: ${it.toString().take(300)}") }
    } catch (e: Throwable) {
        failures += "$name: ${e.javaClass.simpleName} ${e.message.orEmpty().take(300)}"
        println("FAIL ${failures.last()}")
        null
    }

    private fun body(text: String) = Json.parseToJsonElement(text).jsonObject
    private fun done() = assertTrue(failures.joinToString("\n", "\n"), failures.isEmpty())

    /** A 2x2 red PNG. */
    private val png = java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFklEQVR4nGP8z8DAwMDAxMDAwMDAAAANHQEDasKb6QAAAABJRU5ErkJggg==")

    @Test fun files() = runBlocking<Unit> {
        val c = client("mini")
        val run = UUID.randomUUID().toString().take(6)
        step("list root") { c.listFiles() }
        val home = step("list Home") { c.listFiles("Home") }
        val base = if (home?.can_add == true) "Home" else ""
        val folder = step("new folder") { c.newFolder(base, "Contract $run") } ?: return@runBlocking done()
        step("upload") { c.upload(folder.path, "Fișă de lectură.txt", "salut".toByteArray(), "text/plain") }
        step("upload odd name") { c.upload(folder.path, "a \"quoted\"; name.txt", "x".toByteArray(), "text/plain") }
        step("upload skip") { check(!c.upload(folder.path, "Fișă de lectură.txt", "n".toByteArray(), "text/plain", Conflict.Skip)) }
        step("upload replace") { c.upload(folder.path, "Fișă de lectură.txt", "nou".toByteArray(), "text/plain", Conflict.Replace) }
        step("upload picture") { c.upload(folder.path, "p.png", png, "image/png") }
        val listing = step("list folder") { c.listFiles(folder.path) }
        step("names kept") { check(listing!!.items.map { it.name }.containsAll(listOf("Fișă de lectură.txt", "p.png", "a -quoted-; name.txt"))) { listing.items.map { it.name }.toString() } }
        val text = "${folder.path}/Fișă de lectură.txt"
        step("read text") { check(c.readText(text) == "nou") }
        step("save text") { c.saveText(text, "altceva") }
        step("read bytes") { c.readBytes(text).size }
        step("thumbnail") { c.thumbnail("${folder.path}/p.png").size }
        step("search") { c.searchFiles("lectur").size.also { check(it > 0) } }
        step("recent") { c.recent().size }
        val renamed = step("rename") { c.rename(text, "r.txt") }
        val sub = step("sub folder") { c.newFolder(folder.path, "sub") }
        if (renamed != null && sub != null) step("move") { c.move(renamed.path, sub.path) }
        val gone = step("delete") { c.delete(folder.path) }
        step("trash") { c.trash().size }
        if (gone != null) {
            step("restore") { c.restore(gone.trash_id) }
            val again = step("delete again") { c.delete(folder.path) }
            if (again != null) step("purge") { c.purge(again.trash_id) }
        }
        done()
    }

    @Test fun notes() = runBlocking<Unit> {
        val c = client("mini")
        val book = seed().text("book")
        val uid = UUID.randomUUID().toString()
        step("index") { c.notebookIndex() }
        step("bodies") { c.noteBodies(listOf("n1")) }
        step("library") { c.notebookLibrary() }
        step("new note") { c.saveNote(uid, body("""{"title":"Phone","note_type":"Idea","tags":["Study"],"pinned":true,"properties":{"k":"v"},"blocks":[{"id":"a","type":"paragraph","data":{"text":"x"}}]}""")) }
        step("change note") { c.saveNote(uid, body("""{"blocks":[{"id":"a","type":"paragraph","data":{"text":"y"}}],"base":""}""")) }
        step("note sources") { c.setNoteSources(uid, listOf(book)) }
        val source = UUID.randomUUID().toString()
        step("new source") { c.saveSource(source, body("""{"type":"book","title":"Phone book $uid","authors":[{"family":"Ion","given":"A"}],"year":"2020","keywords":["x"]}"""), false) }
        step("change source") { c.saveSource(source, body("""{"publisher":"Q"}"""), false) }
        step("duplicate source") {
            try { c.saveSource(UUID.randomUUID().toString(), body("""{"type":"book","title":"A book","authors":[{"family":"Pop","given":"Ana"}],"year":"2001"}"""), false); error("kept") } catch (e: DuplicateSource) { check(e.message!!.isNotBlank()); e.existing }
        }
        step("source kept") { c.notebookLibrary().sources.first { it.uid == source }.also { check(it.publisher == "Q" && it.authors.size == 1) { it.toString() } } }
        step("edition details") { c.notebookLibrary().sources.first { it.uid == book }.also { check(it.publisher == "Edi" && it.isbn.isNotBlank()) { it.toString() } } }
        val entry = UUID.randomUUID().toString()
        step("new entry") { c.saveEntry(entry, body("""{"name":"Idea $uid","kind":"Term","subject":"Logic","aliases":["alt"],"definition":"d","sections":[{"title":"s","text":"t"}]}""")) }
        step("entry kept") { c.notebookLibrary().entries.first { it.uid == entry }.also { check(it.sections.size == 1 && it.aliases == listOf("alt")) { it.toString() } } }
        step("citation") { c.sourceCitation(book) }
        val image = step("upload image") { c.uploadNoteImage(png) }
        if (image != null) step("read image") { c.noteImage(image.id).second }
        val week = "2030-W05"
        val first = UUID.randomUUID().toString()
        step("journal") { c.saveNote(first, body("""{"title":"$week","journal_week":"$week","blocks":[{"type":"paragraph","data":{"text":"one"}}]}""")) }
        step("journal merge") { c.saveNote(UUID.randomUUID().toString(), body("""{"title":"$week","journal_week":"$week","blocks":[{"type":"paragraph","data":{"text":"two"}}]}""")).also { check(it.merged_into != null) } }
        done()
    }

    @Test fun productivity() = runBlocking<Unit> {
        val c = client("mini")
        val today = LocalDate.now()
        step("tasks") { c.tasks().also { check(it.none { t -> t.uid == "h1" }) } }
        step("events") { c.events(today.toString(), today.plusDays(60).toString()).also { check(it.size >= 5) { it.size } } }
        step("spaces") { c.spaces().also { check(it.any { s -> "Study" in s.tags }) } }
        val task = step("create task") { c.createTask(body("""{"title":"New","description":"","status":"active","due_at":"${today}T12:00","start_at":"$today","tags":["Study"]}""")) }
        if (task != null) {
            step("read one task") { c.task(task.uid).also { check(it.updated_at != null) } }
            step("finish task") { c.changeTask(task.uid, body("""{"status":"done"}""")).also { check(it.completed_at != null) } }
            step("clear due") { c.changeTask(task.uid, body("""{"due_at":""}""")).also { check(it.due_at == null) } }
            step("change tags to another space") { c.changeTask(task.uid, body("""{"tags":["Home"]}""")).also { check(it.tags == listOf("Home")) { it.tags } } }
            step("tags of two spaces refused") { refused(422) { c.changeTask(task.uid, body("""{"tags":["Home","Study"]}""")) } }
            step("unknown tag refused") { refused(422) { c.changeTask(task.uid, body("""{"tags":["nonsense"]}""")) } }
            step("habit is no task") { refused(404) { c.changeTask("h1", body("""{"title":"x"}""")) } }
            step("delete task") { c.deleteTask(task.uid) }
        }
        step("two spaces on a new task") { refused(422) { c.createTask(body("""{"title":"two","tags":["Home","Study"]}""")) }; check(c.tasks().none { it.title == "two" }) { "half written" } }
        val event = step("create event") { c.createEvent(body("""{"title":"Ev","description":"","start_at":"${today}T00:00","end_at":"${today}T23:59","all_day":true,"location":"","tags":[]}""")) }
        if (event != null) {
            step("change event") { c.changeEvent(event.uid, body("""{"all_day":false,"start_at":"${today}T09:00","end_at":"${today}T10:00","location":"Room"}""")) }
            step("delete event") { c.deleteEvent(event.uid) }
        }
        step("delete one occurrence") {
            val all = c.events(today.toString(), today.plusDays(60).toString()).filter { it.series_uid != null }
            c.deleteEvent(all.last().uid); check(c.events(today.toString(), today.plusDays(60).toString()).count { it.series_uid != null } == all.size - 1)
        }
        step("habits") { c.habits().also { check(it.size >= 2) } }
        step("habit") { c.habit("h1") }
        step("period habit") { c.habit("h2") }
        step("habit day") { c.setHabitDay("h1", today.toString(), 1.0, "n") }
        step("clear habit day") { c.setHabitDay("h1", today.toString(), 0.0, "") }
        done()
    }

    private suspend fun refused(status: Int, call: suspend () -> Unit) {
        try { call() } catch (e: ApiException) { check(e.status == status) { "${e.status} ${e.message}" }; return }
        error("accepted")
    }

    @Test fun media() = runBlocking<Unit> {
        val c = client("media")
        val book = seed().text("book")
        val edition = seed().text("edition")
        step("items") { c.mediaItems().size }
        step("reading") { c.reading(book) }
        step("download book") { File.createTempFile("book", "").also { it.delete(); c.downloadBook(book, BookFile(edition, "PDF"), it) }.length() }
        step("position") { c.savePosition(book, "p", 0.5, Instant.now().toString()) }
        step("highlight") { c.addHighlight(book, Highlight("hl1", 1, "x", "quote", "n", "yellow")) }
        step("bookmark") { c.addBookmark(book, Bookmark("bm1", 1, "x", "p. 1", 0.1)) }
        step("reading again") { c.reading(book).also { check(it.highlights.size == 1 && it.bookmarks.size == 1) } }
        step("remove highlight") { c.removeHighlight(book, "hl1") }
        step("remove bookmark") { c.removeBookmark(book, "bm1") }
        step("citation") { c.citation(book, edition) }
        step("time") { c.addReadingTime(book, LocalDate.now().toString(), 60) }
        step("reading stats") { listOf("week", "month", "year", "all").map { c.readingStats(it) } }
        step("status") { c.setStatus(book, "current") }
        step("rate") { c.setRating(book, 4.0, emptyMap()) }
        step("rating") { c.rating(book) }
        step("lookups") { c.lookups() }
        step("items again") { c.mediaItems().first { it.uid == book } }
        val tracks = step("tracks") { c.tracks().also { check(it.size == 2) { it.size } } }
        if (!tracks.isNullOrEmpty()) {
            val t = tracks.first()
            step("download track") { File.createTempFile("track", "").also { it.delete(); c.downloadTrack(t, it) }.length() }
            step("track cover") { c.get(c.trackCoverUrl(t, 200).substringAfter("/api/v1/")).length }
            step("lyrics") { c.lyrics(t) }
            step("lyrics online") { c.setLyricsOnline(false) }
            step("plays") { c.sendPlays(listOf(Play(UUID.randomUUID().toString(), t.path, Instant.now().toString(), LocalDate.now().toString(), 3))) }
            step("favourite") { c.setFavourite(t.path, true) }
            val list = UUID.randomUUID().toString()
            step("new playlist") { c.newPlaylist(list, "Mine $list", tracks.map { it.path }) }
            step("smart playlist") { c.newPlaylist(UUID.randomUUID().toString(), "Smart $list", rules = Rules(genre = "Jazz", limit = 10)) }
            step("change playlist") { c.changePlaylist(list, description = "d", tracks = listOf(t.path)) }
            step("playlist picture") { c.setPlaylistPicture(list, png) }
            step("playlists") { c.playlists().also { p -> val mine = p.items.first { it.uid == list }; check(mine.picture.isNotEmpty() && mine.tracks.size == 1) { mine } } }
            step("read playlist picture") { c.get(c.playlistPictureUrl(Playlist(list, "")).substringAfter("/api/v1/")).length }
            step("delete playlist") { c.deletePlaylist(list) }
            step("restore playlist") { c.restorePlaylist(list) }
            step("listening stats") { c.listeningStats("all") }
        }
        val saved = step("save picture") { c.savePicture(png, "Red", "colour,red", "", "https://example.org") }
        step("art") { c.art(false) }
        if (saved != null) {
            step("picture") { c.get("media/art/items/${saved.uid}/image?size=480").length }
        }
        done()
    }
}
