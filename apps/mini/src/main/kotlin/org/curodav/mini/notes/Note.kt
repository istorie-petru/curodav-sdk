package org.curodav.mini.notes

import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.DataArray
import androidx.compose.material.icons.filled.Title
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Superscript
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavTopBar
import org.curodav.mini.notes.data.Blocks
import org.curodav.mini.notes.data.Note
import org.curodav.mini.notes.data.Snapshot
import org.curodav.mini.notes.data.Weeks
import org.curodav.sdk.NotebookLibrary

/** The sheet open over a note. */
sealed interface Panel {
    data object Add : Panel
    data object Style : Panel
    data object LinkKind : Panel
    data object Link : Panel
    data class Url(val href: String) : Panel
    data class Block(val index: Int, val count: Int) : Panel
    data class Endnote(val id: String, val note: String, val kind: String, val data: String, val cite: String) : Panel
    /** Cite a source: a new endnote, or `replace` an existing one. */
    data class Cite(val replace: String = "") : Panel
    data class Outline(val headings: List<Heading>) : Panel
    data object Bibliography : Panel
    data object Properties : Panel
    data object Filing : Panel
}

data class Heading(val position: Int, val level: Int, val text: String)

private fun Color.css() = "#%06x".format(toArgb() and 0xFFFFFF)

@Composable
fun NoteScreen(screen: Screen.Editor, state: UiState, snapshot: Snapshot, library: NotebookLibrary, model: NotesViewModel) {
    val note = snapshot.notes[screen.uid]
    if (note == null) {
        Scaffold(topBar = { CurodavTopBar("Note", onBack = model::back) }) { pad -> CurodavEmpty("This note is no longer here", Modifier.padding(pad).fillMaxSize()) }
        return
    }
    if (!note.loaded) {
        Scaffold(topBar = { CurodavTopBar(note.meta.title, onBack = model::back) }) { pad ->
            if (state.syncing) CurodavLoading(Modifier.padding(pad).fillMaxSize()) else CurodavEmpty("This note's text is not on the phone yet. Connect to the server to read it.", Modifier.padding(pad).fillMaxSize())
        }
        return
    }
    NoteEditor(screen, note, state, snapshot, library, model)
}

@Composable
private fun NoteEditor(screen: Screen.Editor, note: Note, state: UiState, snapshot: Snapshot, library: NotebookLibrary, model: NotesViewModel) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var editor by remember { mutableStateOf(EditorState()) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var ready by remember { mutableStateOf(false) }
    var readOnly by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(note.meta.title.takeUnless { it == "Untitled" }.orEmpty()) }
    // The text the page holds, so only a change made elsewhere reloads it.
    val shown = remember { object { var blocks: JsonArray? = null; var view: EditorView? = null } }
    val labels = remember(library.sources) { JsonObject(library.sources.associate { it.uid to JsonPrimitive(it.title) }).toString() }
    val names by model.names.collectAsState()
    // The sources [@ offers, from the phone's copy of the library.
    val sources = remember(library.sources) {
        JsonArray(library.sources.map { s ->
            buildJsonObject { put("uid", s.uid); put("title", s.title); put("detail", listOf(s.authors.joinToString(", ") { it.name }, s.year).filter { it.isNotBlank() }.joinToString(", ")) }
        }).toString()
    }
    var reading by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val theme = buildJsonObject {
        put("--bg-base", colors.background.css()); put("--fg-primary", colors.onBackground.css()); put("--accent", colors.primary.css())
        put("dark", (colors.background.red + colors.background.green + colors.background.blue) < 1.5f)
    }.toString()

    fun load() {
        val view = shown.view ?: return
        val blocks = model.store.note(screen.uid)?.blocks ?: return
        shown.blocks = blocks
        view.call("theme($theme)")
        view.call("load($blocks, {labels: $labels, names: $names, sources: $sources, reading: $reading})")
        if (screen.editing) view.postDelayed({ view.requestFocus(); view.call("focus()") }, 250)
    }

    /** Takes the last words off the page, then moves on. */
    fun leave(then: () -> Unit) {
        val view = shown.view
        focus.clearFocus()
        if (view == null || !ready) then() else view.evaluateJavascript("window.CurodavMobile && CurodavMobile.flush()") { view.post(then) }
    }

    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val src = model.addPicture(uri)
            if (src == null) model.say("That picture could not be read") else shown.view?.call("insertPicture(${quoted(src)}, \"\")")
        }
    }
    fun choosePicture() = pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    val events = object : EditorEvents {
        override fun ready() { ready = true; load() }
        override fun changed(blocks: JsonArray) { shown.blocks = blocks; model.write(screen.uid, blocks) }
        override fun state(state: EditorState) { editor = state }
        override fun asked(what: String, data: JsonObject) {
            when (what) {
                "loaded" -> readOnly = if (data.flag("readOnly")) (data["reasons"] as? JsonArray)?.joinToString { (it as? JsonPrimitive)?.content.orEmpty() }.orEmpty() else null
                "endnote" -> panel = Panel.Endnote(data.text("id"), data.text("note"), data.text("kind"), data.text("data"), data.text("cite"))
                "block" -> panel = Panel.Block(data.text("index").toIntOrNull() ?: 0, data.text("count").toIntOrNull() ?: 1)
                "open" -> {
                    val uid = data.text("uid")
                    when (data.text("type")) {
                        "note", "doc" -> if (model.store.note(uid) != null) leave { model.show(Screen.Editor(uid)) } else model.say("That note is not on the phone")
                        "entry" -> if (library.entries.any { it.uid == uid }) leave { model.show(Screen.EntryView(uid)) } else model.say("That entry is not on the phone")
                        else -> {
                            val url = Uri.parse(data.text("href"))
                            if (url.scheme in setOf("http", "https", "mailto")) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                        }
                    }
                }
                "pick" -> when (data.text("what")) { "link" -> panel = Panel.Link; "picture" -> choosePicture(); "url" -> panel = Panel.Url(data.text("href")) }
            }
        }
    }
    val handler = remember { object { lateinit var events: EditorEvents } }
    handler.events = events

    // Newer text from the server is shown once the caret is out of the page.
    LaunchedEffect(note.blocks, editor.focused, ready) { if (ready && !editor.focused && shown.blocks != null && shown.blocks != note.blocks) load() }
    LaunchedEffect(labels, ready) { if (ready) shown.view?.call("labels($labels)") }
    LaunchedEffect(names, ready) { if (ready) shown.view?.call("names($names)") }
    LaunchedEffect(sources, ready) { if (ready) shown.view?.call("sources($sources)") }
    LaunchedEffect(theme, ready) { if (ready) shown.view?.call("theme($theme)") }
    LaunchedEffect(note.meta.title) { if (title.isBlank() && note.meta.title != "Untitled") title = note.meta.title }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) shown.view?.call("flush()") }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    BackHandler { leave(model::back) }

    val week = note.meta.journal_week
    Scaffold(topBar = {
        CurodavTopBar(if (week.isNotEmpty()) "Week ${Weeks.number(week)}, ${Weeks.year(week)}" else org.curodav.mini.notes.data.Paths.label(org.curodav.mini.notes.data.Paths.folder(note.meta)).orEmpty(), onBack = { leave(model::back) }) {
            // Writing is the Markdown text; Read shows the note as it will look.
            if (readOnly == null) IconButton(onClick = { reading = !reading; focus.clearFocus(); shown.view?.call("read($reading)") }) {
                Icon(if (reading) Icons.Filled.Edit else Icons.Filled.Visibility, if (reading) "Write" else "Read")
            }
            IconButton(onClick = { model.pin(note.uid, !note.meta.pinned) }) {
                Icon(if (note.meta.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (note.meta.pinned) "Unpin" else "Pin", tint = if (note.meta.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun item(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { menu = false; action() })
                    item("Outline") {
                        shown.view?.evaluateJavascript("window.CurodavMobile && CurodavMobile.outline()") { answer ->
                            val list = runCatching { Json.parseToJsonElement((Json.parseToJsonElement(answer) as JsonPrimitive).content).jsonArray.filterIsInstance<JsonObject>() }.getOrDefault(emptyList())
                            panel = Panel.Outline(list.map { Heading(it.text("pos").toIntOrNull() ?: 0, it.text("level").toIntOrNull() ?: 1, it.text("text")) })
                        }
                    }
                    item("Bibliography") { panel = Panel.Bibliography }
                    item("Properties") { panel = Panel.Properties }
                    if (week.isEmpty()) item("Tags and type") { panel = Panel.Filing }
                    item("Share as Markdown") {
                        leave {
                            val now = model.store.note(note.uid) ?: return@leave
                            shown.view?.evaluateJavascript("window.CurodavMobile && CurodavMobile.markdown()") { answer ->
                                val text = runCatching { (Json.parseToJsonElement(answer) as JsonPrimitive).content }.getOrNull() ?: Blocks.markdown(now.meta.title, now.blocks)
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, now.meta.title).putExtra(Intent.EXTRA_TEXT, "# ${now.meta.title}\n\n$text")
                                context.startActivity(Intent.createChooser(send, "Share note"))
                            }
                        }
                    }
                }
            }
        }
    }) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().imePadding()) {
            readOnly?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text("Read only on the phone: this note holds $it, which the editor here cannot keep unchanged.", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (note.problem.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Not sent: ${note.problem}", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall)
            }
            if (week.isEmpty()) BasicTextField(title, { title = it.replace("\n", " "); model.rename(note.uid, title.ifBlank { "Untitled" }) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm),
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = MaterialTheme.colorScheme.onBackground), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { field -> Box { if (title.isEmpty()) Text("Untitled", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.outline); field() } })
            // Where the server keeps this note: its file, named by the title, in the folder of its space and tag.
            Text(remember(note.meta) { org.curodav.mini.notes.data.Paths.path(note.meta).removePrefix("Collections/") }, Modifier.fillMaxWidth()
                .clickable(enabled = week.isEmpty()) { panel = Panel.Filing }.padding(horizontal = CurodavSpacing.Lg).padding(bottom = CurodavSpacing.Xs),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            AndroidView(factory = { ctx ->
                EditorView(ctx, object : EditorEvents {
                    override fun ready() = handler.events.ready()
                    override fun changed(blocks: JsonArray) = handler.events.changed(blocks)
                    override fun state(state: EditorState) = handler.events.state(state)
                    override fun asked(what: String, data: JsonObject) = handler.events.asked(what, data)
                }, model::picture).also { shown.view = it }
            }, onRelease = { it.destroy(); shown.view = null }, modifier = Modifier.weight(1f).fillMaxWidth())
            if (editor.focused && readOnly == null && !reading) Toolbar(editor, { name, argument -> shown.view?.command(name, argument) }, { panel = it }, ::choosePicture)
        }
    }
    panel?.let { open ->
        NotePanel(open, note, state, snapshot, library, model, close = { panel = null }, show = { panel = it },
            page = { script -> shown.view?.call(script) }, picture = ::choosePicture, openScreen = { next -> panel = null; leave { model.show(next) } })
    }
}

/** The bar above the keyboard: it writes the Markdown markers, and opens the pickers that fill in names and pictures. */
@Composable
private fun Toolbar(editor: EditorState, command: (String, String?) -> Unit, show: (Panel) -> Unit, picture: () -> Unit) {
    @Composable fun button(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) { Icon(icon, label) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            button(Icons.Filled.Add, "Insert a block (slash menu)") { command("slash", null) }
            button(Icons.AutoMirrored.Filled.Undo, "Undo", editor.undo) { command("undo", null) }
            button(Icons.AutoMirrored.Filled.Redo, "Redo", editor.redo) { command("redo", null) }
            button(Icons.Filled.Title, "Heading") { command("heading", null) }
            button(Icons.Filled.FormatBold, "Bold") { command("bold", null) }
            button(Icons.Filled.FormatItalic, "Italic") { command("italic", null) }
            button(Icons.AutoMirrored.Filled.FormatListBulleted, "List") { command("list", null) }
            button(Icons.AutoMirrored.Filled.FormatIndentIncrease, "Indent", editor.list) { command("indent", null) }
            button(Icons.AutoMirrored.Filled.FormatIndentDecrease, "Outdent", editor.list) { command("outdent", null) }
            button(Icons.Filled.Superscript, "Endnote") { command("endnote", null) }
            button(Icons.Filled.FormatQuote, "Cite a source") { command("cite", null) }
            button(Icons.Filled.DataArray, "Link to a note") { command("wikilink", null) }
            button(Icons.Filled.Link, "Web link") { show(Panel.Url("")) }
            button(Icons.Filled.Image, "Picture", onClick = picture)
            button(Icons.Filled.TextFormat, "Style") { show(Panel.Style) }
        }
    }
}
