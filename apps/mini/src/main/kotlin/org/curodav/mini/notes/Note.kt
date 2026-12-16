package org.curodav.mini.notes

import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.DataArray
import androidx.compose.material.icons.filled.Title
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavPill
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.clickable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
    /** The Insert sheet; `list` adds Indent and Outdent when the caret is in a list. */
    data class Add(val list: Boolean = false) : Panel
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
        // Only back and ⋯: the note's own title is the page's heading, and everything else waits in the menu.
        CurodavTopBar(if (week.isNotEmpty()) "Week ${Weeks.number(week)}, ${Weeks.year(week)}" else "", onBack = { leave(model::back) }) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun item(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { menu = false; action() })
                    item(if (note.meta.pinned) "Unpin" else "Pin") { model.pin(note.uid, !note.meta.pinned) }
                    // The Markdown is always the page; Preview shows the note as it will look, read only.
                    if (readOnly == null) item(if (reading) "Back to writing" else "Preview") { reading = !reading; focus.clearFocus(); shown.view?.call("read($reading)") }
                    item("Outline") {
                        shown.view?.evaluateJavascript("window.CurodavMobile && CurodavMobile.outline()") { answer ->
                            val list = runCatching { Json.parseToJsonElement((Json.parseToJsonElement(answer) as JsonPrimitive).content).jsonArray.filterIsInstance<JsonObject>() }.getOrDefault(emptyList())
                            panel = Panel.Outline(list.map { Heading(it.text("pos").toIntOrNull() ?: 0, it.text("level").toIntOrNull() ?: 1, it.text("text")) })
                        }
                    }
                    item("Bibliography") { panel = Panel.Bibliography }
                    if (week.isEmpty()) item("Space, tag and type") { panel = Panel.Filing }
                    item("Properties") { panel = Panel.Properties }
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
        // The keyboard (or the gesture bar) needs room only past what already sits below this screen, such as the offline strip:
        // plain imePadding counted that twice and left a gap between the keys and the keyboard.
        val density = LocalDensity.current
        var below by remember { mutableIntStateOf(0) }
        val inset = maxOf(WindowInsets.ime.getBottom(density), WindowInsets.navigationBars.getBottom(density))
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize()
            .onGloballyPositioned { below = (it.findRootCoordinates().size.height - it.positionInRoot().y - it.size.height).toInt().coerceAtLeast(0) }
            .padding(bottom = with(density) { (inset - below).coerceAtLeast(0).toDp() })
            .consumeWindowInsets(WindowInsets.ime.union(WindowInsets.navigationBars))) {
            readOnly?.let {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text("Read only on the phone: this note holds $it, which the editor here cannot keep unchanged.", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (note.problem.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text("Not sent: ${note.problem}", Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall)
            }
            if (week.isEmpty()) BasicTextField(title, { title = it.replace("\n", " "); model.rename(note.uid, title.ifBlank { "Untitled" }) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl).padding(top = CurodavSpacing.Xs),
                textStyle = MaterialTheme.typography.headlineMedium.copy(color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { field -> Box { if (title.isEmpty()) Text("Untitled", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.outline); field() } })
            // The space and tags as quiet pills; a tap files the note elsewhere.
            if (week.isEmpty()) {
                val pills = remember(note.meta.space, note.meta.tags) { listOf(note.meta.space).filter { it.isNotBlank() } + note.meta.tags }
                Row(Modifier.fillMaxWidth().clickable { panel = Panel.Filing }.padding(horizontal = CurodavSpacing.Xl, vertical = CurodavSpacing.Sm).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                    if (pills.isEmpty()) CurodavPill("Unfiled") else pills.forEach { CurodavPill(it) }
                }
            }
            AndroidView(factory = { ctx ->
                EditorView(ctx, object : EditorEvents {
                    override fun ready() = handler.events.ready()
                    override fun changed(blocks: JsonArray) = handler.events.changed(blocks)
                    override fun state(state: EditorState) = handler.events.state(state)
                    override fun asked(what: String, data: JsonObject) = handler.events.asked(what, data)
                }, model::picture).also { shown.view = it }
            }, onRelease = { it.destroy(); shown.view = null }, modifier = Modifier.weight(1f).fillMaxWidth())
            if (editor.focused && readOnly == null && !reading) Toolbar(editor, { name, argument -> shown.view?.command(name, argument) }) { panel = it }
        }
    }
    panel?.let { open ->
        NotePanel(open, note, state, snapshot, library, model, close = { panel = null }, show = { panel = it },
            page = { script -> shown.view?.call(script) }, picture = ::choosePicture, openScreen = { next -> panel = null; leave { model.show(next) } })
    }
}

/** The bar above the keyboard: six keys. Undo (hold for redo), heading, bold, list, link to a note, and + for the rest. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Toolbar(editor: EditorState, command: (String, String?) -> Unit, show: (Panel) -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun RowScope.key(icon: ImageVector, label: String, enabled: Boolean = true, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) =
        Box(Modifier.weight(1f).height(48.dp).combinedClickable(enabled = enabled, onClickLabel = label, onClick = onClick, onLongClick = onLongClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
        }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            key(Icons.AutoMirrored.Filled.Undo, "Undo", editor.undo || editor.redo, onLongClick = { command("redo", null) }) { command("undo", null) }
            key(Icons.Filled.Title, "Heading") { command("heading", null) }
            key(Icons.Filled.FormatBold, "Bold") { command("bold", null) }
            key(Icons.AutoMirrored.Filled.FormatListBulleted, "List") { command("list", null) }
            key(Icons.Filled.DataArray, "Link to a note") { command("wikilink", null) }
            key(Icons.Filled.Add, "Insert") { show(Panel.Add(editor.list)) }
        }
    }
}
