package org.curodav.captures

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import org.curodav.design.curodavPress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import org.curodav.captures.cloud.CloudState
import org.curodav.captures.cloud.CloudViewModel
import org.curodav.captures.cloud.Source
import org.curodav.captures.data.LocalMedia
import org.curodav.captures.data.Logic
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavSheet
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavValueRow
import org.curodav.design.ReaderBottom
import org.curodav.design.ReaderTop
import org.curodav.sdk.Capture
import org.curodav.sdk.captureFileUrl

/** A picture to pinch and drag; a double tap zooms in and out, a single tap shows or hides the bars. */
@Composable
fun ZoomBox(onTap: () -> Unit, content: @Composable (Modifier, Boolean) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }, onDoubleTap = { zoom = if (zoom > 1.01f) 1f else 2.5f; shift = Offset.Zero }) }
        .pointerInput(Unit) {
            // Two fingers zoom; one finger drags only a zoomed picture, so the pager still swipes between pictures.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    val fingers = event.changes.count { it.pressed }
                    if (fingers >= 2 || zoom > 1.01f) {
                        zoom = (zoom * event.calculateZoom()).coerceIn(1f, 6f)
                        val pan = event.calculatePan()
                        val x = size.width * (zoom - 1) / 2; val y = size.height * (zoom - 1) / 2
                        shift = if (zoom <= 1.01f) Offset.Zero else Offset((shift.x + pan.x).coerceIn(-x, x), (shift.y + pan.y).coerceIn(-y, y))
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }) {
        content(Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = shift.x, translationY = shift.y), zoom > 1.5f)
    }
}

/** A video that plays while its page is shown; the server's copy is streamed with the token, a phone's is read where it lies. */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
fun VideoBox(uri: String, authorization: String?, active: Boolean) {
    val context = LocalContext.current
    val player = remember(uri) {
        val factory = if (authorization != null)
            DefaultMediaSourceFactory(DefaultDataSource.Factory(context, DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(false)
                .setDefaultRequestProperties(mapOf("Authorization" to authorization))))
        else DefaultMediaSourceFactory(context)
        ExoPlayer.Builder(context).setMediaSourceFactory(factory).build().apply { setMediaItem(MediaItem.fromUri(uri)); prepare() }
    }
    LaunchedEffect(active) { player.playWhenReady = active; if (!active) player.pause() }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView({ PlayerView(it).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(android.graphics.Color.BLACK); this.player = player
    } }, Modifier.fillMaxSize().background(Color.Black), update = { it.player = player })
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, label) }

/** The server's pictures and videos of one list, to swipe through. */
@Composable
fun CloudViewer(source: Source, start: Int, state: CloudState, model: CloudViewModel, back: () -> Unit, share: (Capture) -> Unit, save: (Capture) -> Unit,
                addToAlbum: (List<String>) -> Unit) {
    val items = state.feed(source).items
    if (items.isEmpty()) { Box(Modifier.fillMaxSize().background(Color.Black)) { CurodavEmpty("Nothing to show") }; return }
    val pager = rememberPagerState(start.coerceIn(items.indices)) { items.size }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    var redating by remember { mutableStateOf(false) }
    val pictures = LocalPictures.current
    val current = items[pager.currentPage.coerceIn(items.indices)]
    LaunchedEffect(pager.currentPage, items.size) { if (pager.currentPage >= items.size - 5) model.more(source) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { items.getOrNull(it)?.uid ?: it }) { page ->
            val item = items[page]
            if (item.video && pictures != null) Box(Modifier.fillMaxSize()) {
                VideoBox(pictures.client.captureFileUrl(item.uid), pictures.client.authorization, page == pager.currentPage)
            } else ZoomBox({ chrome = !chrome }) { modifier, close ->
                if (pictures != null) AsyncImage(pictures.url(item.uid, if (close) 2400 else 1600), item.name, pictures.loader, modifier, contentScale = ContentScale.Fit)
            }
        }
        ReaderTop(chrome, Logic.dayLabel(current.taken_day) + " · " + current.taken_at.drop(11).take(5), current.place, back) {
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Save to this phone") }, { menu = false; save(current) })
                    DropdownMenuItem({ Text("Change date") }, { menu = false; redating = true })
                    if (source is Source.Album) {
                        DropdownMenuItem({ Text("Use as album cover") }, { menu = false; model.coverAlbum(source.uid, current.uid) })
                        DropdownMenuItem({ Text("Remove from album") }, { menu = false; model.removeFromAlbum(source.uid, listOf(current.uid)) })
                    }
                }
            }
        }
        ReaderBottom(chrome) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                when (source) {
                    Source.Bin -> Action(Icons.Filled.RestoreFromTrash, "Put back") { model.restore(listOf(current.uid)) }
                    Source.Archive -> Action(Icons.Filled.Unarchive, "Back to the timeline") { model.archive(listOf(current.uid), false) }
                    else -> {
                        Action(if (current.favourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (current.favourite) "Not a favourite" else "Favourite") {
                            model.favourite(listOf(current.uid), !current.favourite)
                        }
                        Action(Icons.Filled.LibraryAdd, "Add to album") { addToAlbum(listOf(current.uid)) }
                        Action(Icons.Filled.Share, "Share") { share(current) }
                        Action(Icons.Filled.Archive, "Archive") { model.archive(listOf(current.uid), true) }
                        Action(Icons.Filled.Delete, "Move to the bin") { model.bin(listOf(current.uid)) }
                    }
                }
                Action(Icons.Filled.Info, "Information") { info = true; model.loadInfo(current.uid) }
            }
        }
    }
    if (info) InfoSheet(current, state, { info = false })
    if (redating) DateSheet(listOf(current.uid), current.taken_day, model) { redating = false }
}

@Composable
private fun InfoSheet(item: Capture, state: CloudState, close: () -> Unit) {
    val more = state.info[item.uid]
    CurodavSheet(item.name.ifBlank { "Information" }, close) {
        CurodavValueRow("Taken", Logic.dayLabel(item.taken_day) + " " + item.taken_at.drop(11).take(5)) {}
        CurodavValueRow("Size", "${item.width} × ${item.height} · ${Logic.size(item.filesize)}" + if (item.video) " · ${Logic.duration(item.duration)}" else "") {}
        if (item.place.isNotEmpty()) CurodavValueRow("Place", item.place) {}
        if (item.camera.isNotEmpty()) CurodavValueRow("Camera", item.camera) {}
        CurodavValueRow("Albums", more?.albums?.joinToString(", ") { it.name }?.ifBlank { "None" } ?: "…") {}
    }
}

/** The phone's own pictures and videos, to swipe through. */
@Composable
fun PhoneViewer(items: List<LocalMedia>, start: Int, waiting: (LocalMedia) -> Boolean, back: () -> Unit, backUpNow: (LocalMedia) -> Unit, delete: (LocalMedia) -> Unit) {
    if (items.isEmpty()) { Box(Modifier.fillMaxSize().background(Color.Black)) { CurodavEmpty("Nothing to show") }; return }
    val pager = rememberPagerState(start.coerceIn(items.indices)) { items.size }
    var chrome by rememberSaveable { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val current = items[pager.currentPage.coerceIn(items.indices)]
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { items.getOrNull(it)?.hashKey ?: it }) { page ->
            val item = items[page]
            if (item.video) VideoBox(item.uri, null, page == pager.currentPage)
            else if (item.raw) RawPage(item) { chrome = !chrome }
            else ZoomBox({ chrome = !chrome }) { modifier, _ -> AsyncImage(Uri.parse(item.uri), item.name, modifier = modifier, contentScale = ContentScale.Fit) }
        }
        ReaderTop(chrome, Logic.dayLabel(Logic.localDay(current.taken)), current.bucket, back)
        ReaderBottom(chrome) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Action(Icons.Filled.Share, "Share") { sharePhone(context, current) }
                if (waiting(current)) Action(Icons.Filled.CloudUpload, "Upload") { backUpNow(current) }
                else Action(Icons.Filled.CloudDone, "Backed up") {}
                Action(Icons.Filled.Delete, "Delete from this phone") { delete(current) }
                Action(Icons.Filled.Info, "Information") { info = true }
            }
        }
    }
    if (info) CurodavSheet(current.name, { info = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
            CurodavValueRow("Taken", Logic.dayLabel(Logic.localDay(current.taken))) {}
            CurodavValueRow("Folder", current.bucket) {}
            CurodavValueRow("Size", (if (current.width > 0) "${current.width} × ${current.height} · " else "") + Logic.size(current.size)) {}
            CurodavValueRow("Backup", if (waiting(current)) "Not on the server yet" else "On the server") {}
        }
    }
}

fun sharePhone(context: Context, item: LocalMedia) {
    val send = Intent(Intent.ACTION_SEND).setType(item.mime.ifBlank { if (item.video) "video/*" else "image/*" })
        .putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** A RAW file on the phone: most phones cannot draw one, so its small preview (when Android has one) and a word on where it shows in full. */
@Composable
private fun RawPage(item: LocalMedia, toggle: () -> Unit) {
    val context = LocalContext.current
    val preview by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, item.uri) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Thumbnails.load(context, item, 1024) }
    }
    Box(Modifier.fillMaxSize().curodavPress({}, toggle), contentAlignment = Alignment.Center) {
        preview?.let { androidx.compose.foundation.Image(it.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        Text(if (preview == null) "RAW file: no preview on this phone. Once backed up, Photos shows it from the picture inside it."
            else "RAW file · small preview; Photos shows it larger once backed up",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp, start = CurodavSpacing.Lg, end = CurodavSpacing.Lg),
            color = Color.White, style = MaterialTheme.typography.bodySmall)
    }
}
