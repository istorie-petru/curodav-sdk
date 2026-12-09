package org.curodav.pineart.art

import org.curodav.design.CurodavSheet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavConfirmDialog
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.pineart.data.Logic
import org.curodav.pineart.data.Search
import org.curodav.sdk.KeywordCategory

@Composable
private fun Page(title: String, back: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageTitle(title, back) { actions() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl * 2)) { content() }
    }
}

/** Everything carrying one keyword; a sensitive keyword shows here because it was asked for by name. */
@Composable
fun FoundPage(keyword: String, state: ArtState, model: ArtViewModel, back: () -> Unit, open: (List<String>, Int) -> Unit) {
    var search by rememberSaveable(keyword, stateSaver = SearchSaver) { mutableStateOf(Search(keywords = setOf(keyword), sort = state.search.sort, seed = state.search.seed)) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val found = remember(state.art, state.nsfw, search) { Logic.find(state.art, state.nsfw, search) }
    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) Selection(selected, { selected = emptySet() }, state, model) else PageTitle(keyword, back)
        Wall(found, open, selected = selected, select = { selected = if (it in selected) selected - it else selected + it }, empty = "Nothing matches",
            header = { SearchBar(search, state.art, "Search these", { change -> search = change(search) }) })
    }
}

@Composable
fun ProfileSheet(state: ArtState, model: ArtViewModel, close: () -> Unit) {
    var name by remember { mutableStateOf(state.art.profile["display_name"].orEmpty()) }
    var description by remember { mutableStateOf(state.art.profile["description"].orEmpty()) }
    CurodavSheet("Profile", close) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Text under the name") }, maxLines = 3)
        Text("This is your Curodav profile, the same everywhere. For the avatar or banner, open a picture, choose Crop in its menu and pick what it is used as.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CurodavButton("Save", { model.profile(name.trim(), description.trim()); close() }, Modifier.fillMaxWidth())
    }
}

@Composable
fun CategoriesPage(state: ArtState, model: ArtViewModel, back: () -> Unit) {
    var editing by remember { mutableStateOf<KeywordCategory?>(null) }
    Page("Categories", back, { IconButton({ editing = KeywordCategory("") }) { Icon(Icons.Filled.Add, "New category") } }) {
        if (state.art.categories.isEmpty()) CurodavEmpty("Categories group keywords, such as Character, Show or Creator.", Modifier.fillMaxWidth())
        state.art.categories.forEach { c ->
            val count = state.art.keywords.count { it.category.equals(c.name, true) }
            ListItem(headlineContent = { Text(c.name) }, supportingContent = { Text((if (count == 1) "1 keyword" else "$count keywords") + if (c.links_enabled) " · with links" else "") }, modifier = Modifier.clickable { editing = c })
        }
    }
    editing?.let { c ->
        var name by remember { mutableStateOf(c.name) }
        var links by remember { mutableStateOf(c.links_enabled) }
        CurodavSheet(if (c.name.isEmpty()) "New category" else c.name, { editing = null }) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            CurodavSwitchRow("Keywords here have links", links, { links = it }, "Such as a creator's page")
            CurodavButton("Save", { model.saveCategory(c.name.ifEmpty { name.trim() }, name.trim(), links); editing = null }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && '/' !in name)
            if (c.name.isNotEmpty()) TextButton({ model.deleteCategory(c.name); editing = null }) { Text("Delete; its keywords stay", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
fun RulesPage(state: ArtState, model: ArtViewModel, back: () -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Page("Graph rules", back, { IconButton({ adding = true }, enabled = state.art.categories.size >= 2) { Icon(Icons.Filled.Add, "New rule") } }) {
        Text("A rule hides the line between two keywords when a third one already explains it.", Modifier.padding(CurodavSpacing.Lg), color = MaterialTheme.colorScheme.onSurfaceVariant)
        state.art.rules.forEach { r ->
            ListItem(headlineContent = { Text(r.name.ifBlank { "${r.from_category} and ${r.to_category}" }) },
                supportingContent = { Text("No line from ${r.from_category} to ${r.to_category} that has a ${r.via_category}") },
                trailingContent = { IconButton({ model.deleteRule(r.uid) }) { Icon(Icons.Filled.Delete, "Delete the rule") } })
        }
    }
    if (adding) {
        var name by remember { mutableStateOf("") }
        var from by remember { mutableStateOf("") }
        var to by remember { mutableStateOf("") }
        var via by remember { mutableStateOf("") }
        val options = state.art.categories.map { it.name to it.name }
        CurodavSheet("New rule", { adding = false }) {
            Choice("No line from", options, from) { from = it }
            Choice("to", options, to) { to = it }
            Choice("when the second already connects to", options, via) { via = it }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name (optional)") }, singleLine = true)
            CurodavButton("Add", { model.addRule(name.trim(), from, to, via); adding = false }, Modifier.fillMaxWidth(), enabled = from.isNotEmpty() && to.isNotEmpty() && via.isNotEmpty())
        }
    }
}

@Composable
fun CleanupPage(state: ArtState, model: ArtViewModel, back: () -> Unit, open: (List<String>, Int) -> Unit) {
    val used = remember(state.art) { (state.art.items.flatMap { it.tags } + state.art.boards.flatMap { it.query + it.sub_tags }).map { it.lowercase() }.toSet() }
    // Keywords of binned pictures count as unused here only when nothing at all holds them.
    val unused = state.art.keywords.filter { it.name.lowercase() !in used }
    val byUid = remember(state.art) { state.art.items.associateBy { it.uid } }
    var asking by remember { mutableStateOf(false) }
    Page("Cleanup", back) {
        Label("Unused keywords")
        if (unused.isEmpty()) Text("None", Modifier.padding(horizontal = CurodavSpacing.Lg))
        else {
            Text(unused.joinToString(", ") { it.name }, Modifier.padding(horizontal = CurodavSpacing.Lg))
            TextButton({ asking = true }, Modifier.padding(horizontal = CurodavSpacing.Sm)) { Text("Delete them", color = MaterialTheme.colorScheme.error) }
        }
        Label("Look-alike pictures")
        CurodavButton("Look for them", model::findLookAlikes, Modifier.padding(horizontal = CurodavSpacing.Lg), enabled = !state.busy)
        state.lookAlikes?.let { pairs ->
            if (pairs.isEmpty()) Text("No pictures look alike", Modifier.padding(CurodavSpacing.Lg))
            pairs.forEach { pair ->
                val both = pair.mapNotNull { byUid[it] }
                if (both.size == 2) Row(Modifier.fillMaxWidth().padding(CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md), verticalAlignment = Alignment.Top) {
                    both.forEachIndexed { i, p ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Tile(p) { open(both.map { it.uid }, i) }
                            Text("${p.width} × ${p.height}", style = MaterialTheme.typography.labelSmall)
                            TextButton({ model.bin(listOf(p.uid)) }) { Text("Delete this one") }
                        }
                    }
                }
            }
        }
    }
    if (asking) CurodavConfirmDialog("Delete ${unused.size} unused keywords?", "They are on no picture and no board.", "Delete", danger = true,
        onConfirm = { asking = false; model.deleteKeywords(unused.map { it.name }) }, onDismiss = { asking = false })
}

@Composable
fun TrashPage(state: ArtState, model: ArtViewModel, back: () -> Unit) {
    var purging by remember { mutableStateOf<List<String>?>(null) }
    Page("Trash", back, { if (state.art.trash.isNotEmpty()) TextButton({ purging = state.art.trash.map { it.uid } }) { Text("Empty") } }) {
        if (state.art.trash.isEmpty()) CurodavEmpty("The trash is empty", Modifier.fillMaxWidth())
        state.art.trash.forEach { t ->
            ListItem(headlineContent = { Text(t.title.ifBlank { "Picture" }) }, supportingContent = { Text("Deleted ${t.deleted_at.take(10)}") },
                leadingContent = { Thumb(t.uid, t.version, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)), t.color) },
                trailingContent = {
                    Row {
                        IconButton({ model.restore(t.uid) }) { Icon(Icons.Filled.Restore, "Restore") }
                        IconButton({ purging = listOf(t.uid) }) { Icon(Icons.Filled.DeleteForever, "Delete for good", tint = MaterialTheme.colorScheme.error) }
                    }
                })
        }
    }
    purging?.let { uids ->
        CurodavConfirmDialog(if (uids.size == 1) "Delete this picture for good?" else "Delete ${uids.size} pictures for good?", "They cannot be restored afterwards.", "Delete", danger = true,
            onConfirm = { purging = null; model.purge(uids) }, onDismiss = { purging = null })
    }
}
