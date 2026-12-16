package org.curodav.mini.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.util.UUID
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.curodav.design.CurodavMoreOptions
import org.curodav.design.CurodavAction
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavChoices
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavListRow
import org.curodav.design.CurodavSectionHeader
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTextDialog
import org.curodav.design.TagColors
import org.curodav.mini.notes.data.Blocks
import org.curodav.mini.notes.data.Note
import org.curodav.mini.notes.data.Search
import org.curodav.mini.notes.data.Snapshot
import org.curodav.sdk.NotebookLibrary
import org.curodav.sdk.Source

private val turns = listOf("paragraph" to "Text", "h1" to "Heading 1", "h2" to "Heading 2", "h3" to "Heading 3", "bullet" to "Bulleted list",
    "ordered" to "Numbered list", "check" to "Checklist", "quote" to "Quote", "code" to "Code")
private val textColors = listOf("gray", "red", "orange", "yellow", "green", "teal", "blue", "purple", "pink")
private val citeKinds = listOf("auto" to "Automatic", "full" to "Full", "cf." to "Cf.", "idem" to "Idem", "passim" to "Passim", "apud" to "Apud")

@Composable
private fun <T> Picker(label: String, items: List<T>, key: (T) -> String, words: (T) -> String, row: @Composable (T) -> Unit, extra: (@Composable (String) -> Unit)? = null) {
    var query by remember { mutableStateOf("") }
    val wanted = Search.words(query)
    val found = if (wanted.isEmpty()) items else items.filter { Search.matches(Search.fold(words(it)), wanted) }
    OutlinedTextField(query, { query = it }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = CurodavSpacing.Xl * 17)) {
        if (extra != null) item { extra(query.trim()) }
        if (found.isEmpty()) item { CurodavEmpty("Nothing found", Modifier.fillMaxWidth()) }
        items(found, key = key) { row(it) }
    }
}

@Composable
private fun SourcePicker(library: NotebookLibrary, first: List<String>, onPick: (Source) -> Unit) {
    val ordered = remember(library.sources, first) { library.sources.sortedWith(compareBy<Source>({ it.uid !in first }, { Search.fold(it.authors.firstOrNull()?.family ?: it.title) })) }
    Picker("Search sources", ordered, { it.uid }, { it.title + " " + it.authors.joinToString(" ") { a -> a.name } + " " + it.year }, { SourceRow(it, library) { onPick(it) } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotePanel(panel: Panel, note: Note, state: UiState, snapshot: Snapshot, library: NotebookLibrary, model: NotesViewModel,
              close: () -> Unit, show: (Panel) -> Unit, page: (String) -> Unit, picture: () -> Unit, openScreen: (Screen) -> Unit) {
    fun command(name: String, argument: String? = null) = page("command(${quoted(name)}${argument?.let { ", " + quoted(it) }.orEmpty()})")
    fun done(script: String) { page(script); close() }
    when (panel) {
        // Everything the six keys leave out, each with the Markdown it writes, so it can be typed next time.
        is Panel.Add -> CurodavSheet("Insert", close) {
            @Composable fun row(label: String, icon: ImageVector, markdown: String = "", action: () -> Unit) =
                Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(vertical = CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Lg),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(label, Modifier.weight(1f))
                    if (markdown.isNotEmpty()) Text(markdown, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.outline)
                }
            fun add(kind: String) { command("add", kind); close() }
            if (panel.list) {
                row("Indent", Icons.AutoMirrored.Filled.FormatIndentIncrease) { command("indent"); close() }
                row("Outdent", Icons.AutoMirrored.Filled.FormatIndentDecrease) { command("outdent"); close() }
            }
            row("Cite a source", Icons.AutoMirrored.Filled.MenuBook, "[@") { command("cite"); close() }
            row("Endnote", Icons.Filled.Superscript, "[^") { command("endnote"); close() }
            row("Web link", Icons.Filled.Link, "[ ]( )") { show(Panel.Url("")) }
            row("Picture", Icons.Filled.Image, "![ ]") { close(); picture() }
            row("Checklist", Icons.Filled.Checklist, "- [ ]") { add("check") }
            row("Quote", Icons.Filled.FormatQuote, ">") { add("quote") }
            row("Callout", Icons.Filled.Info, "> [!note]") { add("callout") }
            row("Table", Icons.Filled.TableChart, "|") { add("table") }
            row("Code", Icons.Filled.Code, "```") { add("code") }
            row("Timeline", Icons.Filled.Timeline, ":::") { add("timeline") }
            row("Divider", Icons.Filled.HorizontalRule, "***") { add("divider") }
            row("Italic, highlight, colour", Icons.Filled.TextFormat) { show(Panel.Style) }
        }
        Panel.Style -> CurodavSheet("Style", close) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                listOf("italic" to "Italic", "highlight" to "Highlight", "underline" to "Underline", "strike" to "Strike", "code" to "Code").forEach { (name, label) -> AssistChip({ command(name); close() }, { Text(label) }) }
            }
            Text("Text colour", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                TextButton({ command("color", ""); close() }) { Text("Default") }
                textColors.forEach { c ->
                    Box(Modifier.size(CurodavSpacing.Xl * 1.5f).clip(CircleShape).background(TagColors.of(c)).clickable { command("color", c); close() }.semantics { contentDescription = c })
                }
            }
            Text("Turn this block into", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) { turns.forEach { (kind, name) -> AssistChip({ command("turn", kind); close() }, { Text(name) }) } }
        }
        is Panel.Block -> CurodavSheet("Block", close) {
            if (panel.index > 0) CurodavAction("Move up", Icons.Filled.ArrowUpward) { command("moveUp"); close() }
            if (panel.index < panel.count - 1) CurodavAction("Move down", Icons.Filled.ArrowDownward) { command("moveDown"); close() }
            CurodavAction("Duplicate", Icons.Filled.ContentCopy) { command("duplicate"); close() }
            CurodavAction("Delete", Icons.Filled.Delete, danger = true) { command("delete"); close() }
            Text("Turn into", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) { turns.forEach { (kind, name) -> AssistChip({ command("turn", kind); close() }, { Text(name) }) } }
        }
        Panel.LinkKind -> CurodavSheet("Link", close) {
            CurodavAction("Web address", Icons.Filled.Link) { show(Panel.Url("")) }
            CurodavAction("Note or entry", Icons.Filled.Description) { show(Panel.Link) }
        }
        is Panel.Url -> CurodavTextDialog("Web link", "Address (empty removes the link)", panel.href, "Apply", { typed ->
            val href = typed.trim().let { if (it.isNotEmpty() && "://" !in it && !it.startsWith("mailto:")) "https://$it" else it }
            command("link", href); close()
        }, close)
        Panel.Link -> CurodavSheet("Link to", close, scroll = false) {
            // Entries first, then notes sharing a tag, then the rest.
            val targets = remember(snapshot.notes, library.entries) {
                library.entries.sortedBy { Search.fold(it.name) }.map { Triple("entry", it.uid, it.name) } +
                    snapshot.ordinary().filter { it.uid != note.uid }
                        .sortedWith(compareBy<Note>({ n -> n.meta.tags.none { it in note.meta.tags } }, { Search.fold(it.meta.title) })).map { Triple("doc", it.uid, it.meta.title) }
            }
            fun link(kind: String, uid: String, title: String, type: String = "") = done("insertLink(" + buildJsonObject {
                put("kind", kind); put("uid", uid); put("title", title); put("note_type", type)
                put("color", snapshot.index.tag_colors[note.meta.tags.firstOrNull()] ?: "gray"); put("icon", "file-text")
            } + ")")
            Picker("Search notes and entries", targets, { it.first + it.second }, { it.third }, { (kind, uid, name) ->
                val other = snapshot.notes[uid]
                CurodavListRow(name, if (kind == "entry") Icons.Filled.Sell else Icons.Filled.Description, subtitle = if (kind == "entry") "Entry" else other?.meta?.tags?.joinToString(", ").orEmpty(),
                    onClick = { link(kind, uid, name, other?.meta?.note_type.orEmpty()) })
            }, extra = { query ->
                if (query.isNotEmpty()) CurodavAction("Create note \"$query\"", Icons.Filled.Add) {
                    val uid = model.createNote(query, "", note.meta.tags.firstOrNull().orEmpty(), "")
                    link("doc", uid, query)
                }
            })
        }
        is Panel.Endnote -> EndnoteSheet(panel, library, close, show, ::done)
        is Panel.Cite -> {
            var source by remember { mutableStateOf<Source?>(null) }
            var secondary by remember { mutableStateOf<Source?>(null) }
            var mode by remember { mutableStateOf("auto") }
            var pages by remember { mutableStateOf("") }
            val chosen = source
            CurodavSheet(if (chosen == null) "Cite a source" else if (mode == "apud" && secondary == null) "Quoted in which source?" else "Cite", close, scroll = false) {
                if (chosen == null) SourcePicker(library, note.sources) { source = it }
                else {
                    Text(chosen.title, style = MaterialTheme.typography.titleMedium)
                    CurodavChoices("Kind", citeKinds, mode) { mode = it }
                    if (mode == "apud" && secondary == null) SourcePicker(library, note.sources) { secondary = it }
                    else {
                        if (mode == "apud") secondary?.let { s -> AssistChip({ secondary = null }, { Text("In: ${s.title}", maxLines = 1) }) }
                        OutlinedTextField(pages, { pages = it }, label = { Text("Page") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                            TextButton({ source = null; secondary = null }) { Text("Another source") }
                            CurodavButton(if (panel.replace.isEmpty()) "Insert" else "Change", {
                                val cite = buildJsonObject { put("mode", mode); put("uid", chosen.uid); put("secondary", if (mode == "apud") secondary?.uid.orEmpty() else ""); put("page", pages.trim()) }
                                val added = listOfNotNull(chosen.uid, secondary?.uid?.takeIf { mode == "apud" }).filter { it !in note.sources }
                                if (added.isNotEmpty()) model.setSources(note.uid, note.sources + added)
                                if (panel.replace.isEmpty()) done("insertEndnote($cite)")
                                else done("editNote(${quoted(panel.replace)}, {\"data-cite\": ${quoted(cite.toString())}, \"data-note\": \"\", \"data-footnote-kind\": null, \"data-footnote-data\": null})")
                            })
                        }
                    }
                }
            }
        }
        is Panel.Outline -> CurodavSheet("Outline", close) {
            if (panel.headings.isEmpty()) Text("No headings in this note.")
            panel.headings.forEach { h ->
                Box(Modifier.padding(start = CurodavSpacing.Lg * (h.level - 1).coerceIn(0, 4))) { CurodavAction(h.text.ifBlank { "Empty heading" }) { done("goTo(${h.position})") } }
            }
        }
        Panel.Bibliography -> {
            var adding by remember { mutableStateOf(false) }
            CurodavSheet(if (adding) "Attach a source" else "Bibliography", close, scroll = !adding) {
                if (adding) SourcePicker(library.copy(sources = library.sources.filter { it.uid !in note.sources }), emptyList()) { model.setSources(note.uid, note.sources + it.uid); adding = false }
                else {
                    if (note.sources.isEmpty()) Text("No sources attached.")
                    note.sources.forEach { uid ->
                        val s = library.sources.firstOrNull { it.uid == uid }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable(enabled = s != null) { openScreen(Screen.SourceView(uid)) }.padding(vertical = CurodavSpacing.Sm)) {
                                Text(s?.title ?: "A source not on this phone")
                                s?.let { Text(listOf(it.authors.joinToString(", ") { a -> a.name }, it.year).filter { t -> t.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall) }
                            }
                            IconButton({ model.setSources(note.uid, note.sources - uid) }) { Icon(Icons.Filled.Close, "Detach") }
                        }
                    }
                    CurodavAction("Attach a source", Icons.Filled.Add) { adding = true }
                    if (note.sources.isNotEmpty()) Text("A source cited in an endnote is attached again when the note is saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Panel.Properties -> {
            val rows = remember { mutableStateListOf<Pair<String, String>>().apply { addAll(note.properties.toList()); if (isEmpty()) add("" to "") } }
            CurodavSheet("Properties", close) {
                rows.forEachIndexed { i, (key, value) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                        OutlinedTextField(key, { rows[i] = it to value }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(2f))
                        OutlinedTextField(value, { rows[i] = key to it }, label = { Text("Value") }, modifier = Modifier.weight(3f))
                    }
                }
                CurodavAction("Add a property", Icons.Filled.Add) { rows.add("" to "") }
                CurodavButton("Save", {
                    val kept = rows.filter { it.first.isNotBlank() && it.second.isNotBlank() }.associate { it.first.trim() to it.second.trim() }
                    if (kept != note.properties) model.setProperties(note.uid, kept)
                    close()
                })
            }
        }
        Panel.Filing -> CurodavSheet("Tags and type", close) {
            TagChoices(snapshot, note.meta.tags) { model.setTags(note.uid, it) }
            CurodavChoices("Type", listOf("" to "None") + (snapshot.index.note_types + note.meta.note_type).filter { it.isNotEmpty() }.distinct().map { it to it }, note.meta.note_type) { model.setType(note.uid, it) }
        }
    }
}

/** Tags by space; a note files under one space, so choosing in another space leaves the first. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagChoices(snapshot: Snapshot, selected: List<String>, onChange: (List<String>) -> Unit) {
    val filed = snapshot.index.spaces.flatMap { it.tags }.toSet()
    snapshot.index.spaces.forEach { space ->
        if (space.tags.isNotEmpty()) {
            Text(space.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                space.tags.forEach { tag ->
                    FilterChip(tag in selected, { onChange(if (tag in selected) selected - tag else selected.filter { it in space.tags || it !in filed } + tag) }, { Text(tag) })
                }
            }
        }
    }
    val loose = (snapshot.index.tag_colors.keys + selected).filter { it !in filed }.distinct().sorted()
    if (loose.isNotEmpty()) {
        Text("Other tags", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            loose.forEach { tag -> FilterChip(tag in selected, { onChange(if (tag in selected) selected - tag else selected + tag) }, { Text(tag) }) }
        }
    }
}

@Composable
private fun EndnoteSheet(panel: Panel.Endnote, library: NotebookLibrary, close: () -> Unit, show: (Panel) -> Unit, done: (String) -> Unit) {
    val id = quoted(panel.id)
    val pending = panel.cite.isNotEmpty()
    val generated = !pending && panel.data.isNotEmpty()
    CurodavSheet("Endnote", close) {
        when {
            pending -> Text("This citation is written by the server when the note is next sent.")
            generated -> {
                Text(Blocks.plain(panel.note).ifBlank { "Empty" })
                Text("A generated citation. Remove the generation to edit its words.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CurodavAction("Change the citation", Icons.Filled.FormatQuote) { show(Panel.Cite(panel.id)) }
                CurodavAction("Remove the generation", Icons.Filled.Close) { done("editNote($id, {\"data-footnote-kind\": null, \"data-footnote-data\": null})") }
            }
            else -> {
                val before = Blocks.plain(panel.note)
                var text by remember(panel.id) { mutableStateOf(before) }
                OutlinedTextField(text, { text = it }, label = { Text("Note") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                CurodavButton("Save", {
                    // Left as it was, its formatting stays.
                    if (text == before) close() else done("setNote($id, ${quoted(text.trim().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))})")
                })
                CurodavAction("Cite a source instead", Icons.Filled.FormatQuote) { show(Panel.Cite(panel.id)) }
            }
        }
        if (pending) CurodavAction("Change the citation", Icons.Filled.FormatQuote) { show(Panel.Cite(panel.id)) }
        CurodavAction("Delete the endnote", Icons.Filled.Delete, danger = true) { done("removeNote($id)") }
    }
}

@Composable
fun NewNoteSheet(space: String, tag: String, snapshot: Snapshot, model: NotesViewModel) {
    var title by remember { mutableStateOf("") }
    var template by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf(listOf(tag.ifEmpty { snapshot.index.spaces.firstOrNull { it.name == space }?.tags?.firstOrNull().orEmpty() }).filter { it.isNotEmpty() }) }
    CurodavSheet("New note", model::stopCreating) {
        OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        CurodavButton("Create", {
            val uid = model.createNote(title, template, tags.firstOrNull().orEmpty(), type)
            if (tags.size > 1) model.setTags(uid, tags)
            model.stopCreating(); model.show(Screen.Editor(uid, editing = true))
        })
        // Template, type and tags are set now and then; the title and Create are what a new note needs.
        CurodavMoreOptions("Template, type and tags") {
            val templates = snapshot.notes.values.filter { it.meta.template && it.uid != snapshot.index.journal_template }.sortedBy { it.meta.title }
            if (templates.isNotEmpty()) CurodavChoices("Template", listOf("" to "Blank") + templates.map { it.uid to it.meta.title }, template) { template = it }
            if (snapshot.index.note_types.isNotEmpty()) CurodavChoices("Type", listOf("" to "None") + snapshot.index.note_types.map { it to it }, type) { type = it }
            TagChoices(snapshot, tags) { tags = it }
        }
    }
}

@Composable
fun ShareSheet(shared: Shared, snapshot: Snapshot, model: NotesViewModel) {
    var title by remember { mutableStateOf("") }
    var existing by remember { mutableStateOf(false) }
    CurodavSheet("Add to Notes", model::dismissShared, scroll = false) {
        val what = listOfNotNull(shared.text.takeIf { it.isNotBlank() }?.let { "\"${it.take(120)}\"" }, shared.pictures.size.takeIf { it > 0 }?.let { "$it picture${if (it > 1) "s" else ""}" })
        Text(what.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 3)
        CurodavChoices("", listOf(false to "New note", true to "Existing note"), existing) { existing = it }
        if (!existing) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            CurodavButton("Save", { model.addShared(null, title, shared.text, shared.pictures) })
        } else {
            val notes = remember(snapshot.notes) { snapshot.ordinary().filter { it.loaded }.sortedByDescending { it.meta.updated_at } }
            Picker("Search notes", notes, { it.uid }, { it.meta.title }, { n ->
                CurodavListRow(n.meta.title, Icons.Filled.Description, subtitle = n.meta.tags.joinToString(", "), onClick = { model.addShared(n.uid, "", shared.text, shared.pictures) }) })
        }
    }
}
