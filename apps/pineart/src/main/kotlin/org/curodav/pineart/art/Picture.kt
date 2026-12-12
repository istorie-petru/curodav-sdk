package org.curodav.pineart.art

import org.curodav.design.CurodavSheet
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSpacing
import org.curodav.pineart.LocalCovers
import org.curodav.pineart.data.Logic
import org.curodav.sdk.Picture
import org.curodav.sdk.artImageUrl
import org.curodav.sdk.pictureUrl

/** The web address of a picture's source, or null: only web addresses are opened. */
fun webAddress(value: String) = value.takeIf { it.startsWith("https://") || it.startsWith("http://") }

/** One picture: itself, its title and keywords, and a large wall of what is related. Everything else is behind the dots. */
@Composable
fun PictureScreen(uids: List<String>, start: Int, model: ArtViewModel, state: ArtState, back: () -> Unit, open: (List<String>, Int) -> Unit,
                  keyword: (String) -> Unit, crop: (String) -> Unit) {
    val byUid = remember(state.art) { state.art.items.associateBy { it.uid } }
    val list = remember(uids, byUid) { uids.mapNotNull { byUid[it] } }
    if (list.isEmpty()) { Column(Modifier.fillMaxSize()) { PageTitle("Picture", back); CurodavEmpty("This picture is not here any more", Modifier.fillMaxSize()) }; return }
    val pager = rememberPagerState(start.coerceIn(list.indices)) { list.size }
    var zoomed by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val current = list[pager.currentPage.coerceIn(list.indices)]
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { list.getOrNull(it)?.uid ?: it }) { page ->
            val picture = list[page]
            val related = remember(state.art, state.nsfw, picture.uid) { Logic.related(Logic.visible(state.art.items, state.art.keywords, state.nsfw), picture) }
            PictureBody(picture, state, related, { zoomed = picture.uid }, open, keyword)
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Md)) {
            Round(Icons.AutoMirrored.Filled.ArrowBack, "Back", back)
            Box(Modifier.weight(1f))
            Box {
                var menu by remember { mutableStateOf(false) }
                Round(Icons.Filled.MoreVert, "More") { menu = true }
                DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(18.dp)) {
                    val source = webAddress(current.source_url)
                    listOfNotNull<Triple<String, ImageVector, () -> Unit>>(
                        Triple("Save to board", Icons.Filled.Dashboard) { sheet = "save" },
                        Triple("Share", Icons.Filled.Share) { model.share(current) },
                        Triple("Download", Icons.Filled.Download) { model.download(current) },
                        Triple("Edit", Icons.Filled.Edit) { sheet = "edit" },
                        Triple("Crop", Icons.Filled.Crop) { crop(current.uid) },
                        Triple("Versions", Icons.Filled.Layers) { sheet = "versions" },
                        source?.let { s -> Triple("Source", Icons.Filled.Language) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s))) }; Unit } },
                    ).forEach { (name, icon, run) -> DropdownMenuItem({ Text(name) }, { menu = false; run() }, leadingIcon = { Icon(icon, null) }) }
                    DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, { menu = false; model.bin(listOf(current.uid)) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) })
                }
            }
        }
        zoomed?.let { uid -> byUid[uid]?.let { ZoomView(it) { zoomed = null } } }
    }
    when (sheet) {
        "save" -> SaveToBoard(listOf(current.uid), state, model) { sheet = null }
        "edit" -> EditSheet(current, state, model) { sheet = null }
        "versions" -> VersionsSheet(current, model) { sheet = null }
    }
}

@Composable
private fun Round(icon: ImageVector, label: String, onClick: () -> Unit) =
    Surface(onClick = onClick, shape = CircleShape, color = Color(0x66000000), contentColor = Color.White) { Icon(icon, label, Modifier.padding(10.dp)) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PictureBody(picture: Picture, state: ArtState, related: List<Picture>, zoom: () -> Unit, open: (List<String>, Int) -> Unit, keyword: (String) -> Unit) {
    val covers = LocalCovers.current
    LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(150.dp), Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = CurodavSpacing.Sm, end = CurodavSpacing.Sm, bottom = CurodavSpacing.Xl * 2),
        horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm), verticalItemSpacing = CurodavSpacing.Sm) {
        item(span = StaggeredGridItemSpan.FullLine) {
            Column {
                val ratio = (picture.width.toFloat() / picture.height.coerceAtLeast(1)).coerceIn(0.66f, 2.4f)
                // On a wide screen a landscape picture would run below the screen: its height is held to most of the screen.
                Box(Modifier.fillMaxWidth().wrapContentWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.8f).dp).aspectRatio(ratio, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(24.dp)).background(colourOf(picture.color, MaterialTheme.colorScheme.surfaceContainerHigh)).clickable(onClick = zoom)) {
                    if (covers != null) AsyncImage(covers.client.pictureUrl(picture, 1600), picture.title.ifBlank { "Picture" }, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                if (picture.title.isNotBlank()) Text(picture.title, Modifier.padding(start = CurodavSpacing.Sm, end = CurodavSpacing.Sm, top = CurodavSpacing.Md), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Box(Modifier.height(CurodavSpacing.Md))
                val pills = remember(state.art, state.nsfw, picture.tags) { Logic.rarestFirst(picture.tags, Logic.visible(state.art.items, state.art.keywords, state.nsfw)) }
                FlowRow(Modifier.padding(horizontal = CurodavSpacing.Xs), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    pills.forEach { t -> KeywordChip(t, state.art) { keyword(t) } }
                }
                if (picture.description.isNotBlank()) Text(picture.description, Modifier.padding(horizontal = CurodavSpacing.Sm, vertical = CurodavSpacing.Sm), style = MaterialTheme.typography.bodySmall)
                if (related.isNotEmpty()) Text("Related", Modifier.padding(start = CurodavSpacing.Sm, top = CurodavSpacing.Xl, bottom = CurodavSpacing.Xs), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        items(related, key = { it.uid }) { p -> Tile(p) { open(related.map { it.uid }, related.indexOf(p)) } }
    }
}

/** The picture alone, to pinch and drag; a tap goes back. */
@Composable
private fun ZoomView(picture: Picture, close: () -> Unit) {
    BackHandler(onBack = close)
    val covers = LocalCovers.current
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .pointerInput(Unit) { detectTapGestures(onTap = { close() }, onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2.5f; shift = Offset.Zero }) }
        .pointerInput(Unit) {
            detectTransformGestures { _, pan, by, _ ->
                zoom = (zoom * by).coerceIn(1f, 6f)
                val x = size.width * (zoom - 1) / 2; val y = size.height * (zoom - 1) / 2
                shift = Offset((shift.x + pan.x).coerceIn(-x, x), (shift.y + pan.y).coerceIn(-y, y))
            }
        }) {
        if (covers != null) AsyncImage(covers.client.pictureUrl(picture, if (zoom > 1.5f) 0 else 1600), picture.title.ifBlank { "Picture" }, covers.loader,
            Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = shift.x, translationY = shift.y), contentScale = ContentScale.Fit)
    }
}

/** Boards to put pictures on or take them off, and a way to a new one. */
@Composable
fun SaveToBoard(uids: List<String>, state: ArtState, model: ArtViewModel, close: () -> Unit) {
    var naming by remember { mutableStateOf<String?>(null) }
    CurodavSheet("Save to", close) {
        val boards = state.art.boards.filter { it.by_hand }
        boards.forEach { b ->
            val on = uids.all { it in b.items }
            ListItem(headlineContent = { Text(b.name) }, leadingContent = { Thumb(b.cover, "", Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))) },
                trailingContent = { if (on) Icon(Icons.Filled.Check, "On this board", tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickable { if (on) model.removeFromBoard(uids, b.uid) else model.addToBoard(uids, b.uid); if (uids.size > 1) close() })
        }
        val typed = naming
        if (typed == null) TextButton({ naming = "" }) { Text("New board") }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            OutlinedTextField(typed, { naming = it }, Modifier.weight(1f), label = { Text("Board name") }, singleLine = true)
            Button({ model.saveBoard("", typed.trim(), "", false, false, emptyList(), emptyList(), add = uids); naming = null; close() }, enabled = typed.isNotBlank()) { Text("Create") }
        }
    }
}

@Composable
private fun EditSheet(picture: Picture, state: ArtState, model: ArtViewModel, close: () -> Unit) {
    var title by remember { mutableStateOf(picture.title) }
    var description by remember { mutableStateOf(picture.description) }
    var source by remember { mutableStateOf(picture.source_url) }
    var keywords by remember { mutableStateOf(picture.tags) }
    CurodavSheet("Edit", close) {
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        KeywordPicker(state.art, keywords) { keywords = it }
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Description") }, maxLines = 5)
        OutlinedTextField(source, { source = it }, Modifier.fillMaxWidth(), label = { Text("Source address") }, singleLine = true)
        Text("${picture.width} × ${picture.height} · added ${picture.added_at.take(10)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CurodavButton("Save", { model.edit(picture.uid, title.trim(), description.trim(), source.trim(), keywords); close() }, Modifier.fillMaxWidth())
    }
}

/** The files of one picture: tap to show another, detach one, or add a file. */
@Composable
private fun VersionsSheet(picture: Picture, model: ArtViewModel, close: () -> Unit) {
    var label by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) { model.addVersion(picture.uid, uri, label.trim()); label = "" } }
    CurodavSheet("Versions", close) {
        if (picture.versions.isEmpty()) Text("Only one file. Add a better scan or another edit of it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            items(picture.versions, key = { it.uid }) { v ->
                val shown = v.uid == picture.shown
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Thumb(v.uid, v.version, Modifier.size(104.dp).clip(RoundedCornerShape(14.dp))
                        .border(if (shown) 3.dp else 0.dp, if (shown) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(14.dp))
                        .clickable { model.showVersion(picture.uid, v.uid) })
                    Text(v.label.ifBlank { "${v.width} × ${v.height}" }, style = MaterialTheme.typography.labelSmall)
                    if (v.uid != picture.uid) TextButton({ model.detach(picture.uid, v.uid); close() }) { Text("Detach") }
                }
            }
        }
        OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("Name of the new version (optional)") }, singleLine = true)
        CurodavButton("Add a file", { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth())
    }
}

/** Cutting a part out: drag the corners or the frame, then say what it becomes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CropScreen(uid: String, state: ArtState, model: ArtViewModel, back: () -> Unit) {
    val picture = state.art.items.firstOrNull { it.uid == uid }
    if (picture == null) { Column(Modifier.fillMaxSize()) { PageTitle("Crop", back) }; return }
    var box by remember { mutableStateOf(Rect(0.1f, 0.1f, 0.9f, 0.9f)) }
    var target by rememberSaveable { mutableStateOf("new") }
    var board by rememberSaveable { mutableStateOf("") }
    val covers = LocalCovers.current
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        PageTitle("Crop", back)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(CurodavSpacing.Lg), contentAlignment = Alignment.Center) {
            val ratio = picture.width.toFloat() / picture.height.coerceAtLeast(1)
            val width = if (maxWidth / maxHeight > ratio) maxHeight * ratio else maxWidth
            Box(Modifier.width(width).height(width / ratio)) {
                if (covers != null) AsyncImage(covers.client.pictureUrl(picture, 1600), "The picture to crop", covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().pointerInput(uid) {
                    var corner = 0
                    detectDragGestures(onDragStart = { at ->
                        val x = at.x / size.width; val y = at.y / size.height
                        // The nearest corner is taken when the finger is close to one, else the whole frame moves.
                        val corners = listOf(box.topLeft, box.topRight, box.bottomLeft, box.bottomRight)
                        val near = corners.indices.minBy { (corners[it] - Offset(x, y)).getDistanceSquared() }
                        corner = if ((corners[near] - Offset(x, y)).getDistance() < 0.16f) near + 1 else 0
                    }) { change, drag ->
                        change.consume()
                        val dx = drag.x / size.width; val dy = drag.y / size.height
                        var (l, t, r, b) = box
                        if (corner == 0) { val mx = dx.coerceIn(-l, 1 - r); val my = dy.coerceIn(-t, 1 - b); l += mx; r += mx; t += my; b += my }
                        else {
                            if (corner == 1 || corner == 3) l = (l + dx).coerceIn(0f, r - 0.05f) else r = (r + dx).coerceIn(l + 0.05f, 1f)
                            if (corner <= 2) t = (t + dy).coerceIn(0f, b - 0.05f) else b = (b + dy).coerceIn(t + 0.05f, 1f)
                        }
                        box = Rect(l, t, r, b)
                    }
                }) {
                    val l = box.left * size.width; val t = box.top * size.height; val r = box.right * size.width; val b = box.bottom * size.height
                    val dim = Color(0x99000000)
                    drawRect(dim, Offset.Zero, Size(size.width, t)); drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                    drawRect(dim, Offset(0f, t), Size(l, b - t)); drawRect(dim, Offset(r, t), Size(size.width - r, b - t))
                    drawRect(accent, Offset(l, t), Size(r - l, b - t), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { drawCircle(accent, 9.dp.toPx(), it) }
                }
            }
        }
        Column(Modifier.padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Sm), verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
            Choice("Use as", listOf("new" to "New picture", "avatar" to "Avatar", "banner" to "Banner", "board_cover" to "Board cover"), target) { target = it }
            if (target == "board_cover") Choice("Board", state.art.boards.filter { !it.automatic }.map { it.uid to it.name }, board) { board = it }
            CurodavButton("Crop", { model.crop(uid, listOf(box.left, box.top, box.right, box.bottom), target, board, back) }, Modifier.fillMaxWidth(),
                enabled = !state.busy && (target != "board_cover" || board.isNotEmpty()))
        }
    }
}
