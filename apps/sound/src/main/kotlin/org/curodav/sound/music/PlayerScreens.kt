package org.curodav.sound.music

import org.curodav.design.CurodavSheet
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.curodav.design.AlertKind
import org.curodav.design.CurodavAlert
import org.curodav.design.CurodavAlertHost
import org.curodav.design.CurodavButton
import org.curodav.design.CurodavEmpty
import org.curodav.design.CurodavLoading
import org.curodav.design.CurodavSpacing
import org.curodav.design.CurodavSwitchRow
import org.curodav.design.rememberCurodavAlerts
import org.curodav.sdk.Track

/** A swipe to the side changes song; the content follows the finger and springs back. */
@UnstableApi
@Composable
private fun Modifier.skipSwipe(model: MusicViewModel, shift: Animatable<Float, *>): Modifier {
    val scope = rememberCoroutineScope()
    return pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragCancel = { scope.launch { shift.animateTo(0f) } },
            onDragEnd = {
                val by = shift.value
                scope.launch {
                    if (abs(by) > size.width / 5f) { if (by < 0) model.player.next() else model.player.earlier(); shift.snapTo(-by / 3) }
                    shift.animateTo(0f)
                }
            },
        ) { change, drag -> change.consume(); scope.launch { shift.snapTo(shift.value + drag) } }
    }
}

/** The thin bar above the tabs while there is a queue: tap or swipe up opens the player, a side swipe changes song. */
@UnstableApi
@Composable
fun MiniPlayer(playing: Playing, track: Track?, model: MusicViewModel, open: () -> Unit) {
    if (playing.path == null) return
    val shift = remember { Animatable(0f) }
    val up by rememberUpdatedState(open)
    Surface(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm, vertical = CurodavSpacing.Xs), color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.pointerInput(Unit) { var total = 0f; detectVerticalDragGestures(onDragStart = { total = 0f }, onDragEnd = { if (total < -40) up() }) { _, d -> total += d } }
            .skipSwipe(model, shift)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
                Art(track, Modifier.size(40.dp), 120, MaterialTheme.shapes.small)
                Column(Modifier.weight(1f).offset { IntOffset(shift.value.roundToInt(), 0) }) {
                    Text(track?.title ?: playing.path.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(track?.artist.orEmpty(), maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ playing.path?.let(model::favourite) }) { Icon(if (track?.favourite == true) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Favourite", tint = MaterialTheme.colorScheme.primary) }
                IconButton(onClick = model.player::toggle) { Icon(if (playing.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing.playing) "Pause" else "Play") }
            }
            if (playing.duration > 0) LinearProgressIndicator({ (playing.position.toFloat() / playing.duration).coerceIn(0f, 1f) },
                Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm).height(2.dp), gapSize = 0.dp, drawStopIndicator = {})
        }
    }
}

enum class Panel { Cover, Lyrics, Queue, Equaliser }

/** The full player. Lyrics, the queue and the equaliser take its place and go back to it. */
@UnstableApi
@Composable
fun PlayerScreen(playing: Playing, state: MusicState, model: MusicViewModel, close: () -> Unit) {
    val byPath = remember(state.tracks) { state.tracks.associateBy { it.path } }
    val track = playing.path?.let { byPath[it] }
    var panel by rememberSaveable { mutableStateOf(Panel.Cover) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val open = LocalOpen.current
    val scope = rememberCoroutineScope()
    val down = remember { Animatable(0f) }
    val alerts = rememberCurodavAlerts()
    BackHandler { if (panel != Panel.Cover) panel = Panel.Cover else close() }
    LaunchedEffect(playing.path) { if (playing.path == null) close() }
    LaunchedEffect(state.message) { state.message?.let { model.clearMessage(); alerts.show(it) } }
    Surface(Modifier.fillMaxSize().offset { IntOffset(0, down.value.roundToInt()) }, color = MaterialTheme.colorScheme.background) {
        Box {
            when (panel) {
                Panel.Cover -> Column(Modifier.fillMaxSize().pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragCancel = { scope.launch { down.animateTo(0f) } },
                        onDragEnd = { if (down.value > size.height / 6f) close() else scope.launch { down.animateTo(0f) } },
                    ) { change, drag -> change.consume(); scope.launch { down.snapTo((down.value + drag).coerceAtLeast(0f)) } }
                }.statusBarsPadding().navigationBarsPadding()) {
                    Row(Modifier.fillMaxWidth().padding(CurodavSpacing.Sm)) { IconButton(onClick = close) { Icon(Icons.Filled.KeyboardArrowDown, "Close player") } }
                    Covers(playing, byPath, model, Modifier.weight(1f).fillMaxWidth())
                    Column(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Xl), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(track?.title ?: playing.path.orEmpty(), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Xs)) {
                            if (track != null) {
                                Text(track.artist.ifBlank { "Unknown artist" }, Modifier.weight(1f, false).clickable { close(); open("artist:${Music.owner(track)}") }.padding(vertical = CurodavSpacing.Xs),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                if (track.album.isNotBlank()) Text("• ${track.album}", Modifier.weight(1f, false).clickable { close(); open(Music.albums(listOf(track)).single().key) }.padding(vertical = CurodavSpacing.Xs),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    NowPlayingControls(playing, model)
                    Row(Modifier.fillMaxWidth().padding(top = CurodavSpacing.Xl, bottom = CurodavSpacing.Xl + CurodavSpacing.Md), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md, Alignment.CenterHorizontally)) {
                        IconButton({ panel = Panel.Queue }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, "Queue") }
                        IconButton({ panel = Panel.Lyrics }) { Icon(Icons.Outlined.Lyrics, "Lyrics") }
                        IconButton({ sheet = "sleep" }) {
                            Icon(Icons.Outlined.Timer, "Sleep timer", tint = if (PlaybackService.sleepAt != 0L || PlaybackService.sleepAfterTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                        IconButton({ sheet = "add" }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") }
                        Box {
                            var menu by remember { mutableStateOf(false) }
                            IconButton({ menu = true }) { Icon(Icons.Filled.MoreHoriz, "More") }
                            DropdownMenu(menu, { menu = false }) {
                                val kept = track != null && model.store.file(track).exists()
                                listOfNotNull<Pair<String, () -> Unit>>(
                                    (if (track?.favourite == true) "Remove from favourites" else "Add to favourites") to { playing.path?.let(model::favourite); Unit },
                                    "Equaliser" to { panel = Panel.Equaliser },
                                    track?.let { t -> "Go to album" to { close(); open(Music.albums(listOf(t)).single().key) } },
                                    track?.let { t -> "Go to artist" to { close(); open("artist:${Music.owner(t)}") } },
                                    track?.let { t -> (if (kept) "Remove from this device" else "Keep on this device") to { if (kept) model.removeDownloads(listOf(t)) else model.download(listOf(t)) } },
                                ).forEach { (name, run) -> DropdownMenuItem({ Text(name) }, { menu = false; run() }) }
                            }
                        }
                    }
                }
                Panel.Lyrics -> LyricsScreen(track, playing, state, model) { panel = Panel.Cover }
                Panel.Queue -> QueueView(playing, byPath, model, { panel = Panel.Cover }) { index, path ->
                    alerts.show(CurodavAlert("“${byPath[path]?.title ?: path}” removed", AlertKind.Undo, "Undo", { model.player.insert(index, path) }))
                }
                Panel.Equaliser -> Column(Modifier.fillMaxSize().navigationBarsPadding()) { EqualiserPage(state, model) { panel = Panel.Cover } }
            }
            CurodavAlertHost(alerts, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
        }
    }
    when (sheet) {
        "add" -> playing.path?.let { path -> AddToPlaylist(model, listOf(path)) { sheet = null } }
        "sleep" -> SleepSheet { sheet = null }
    }
}

@Composable
private fun PanelTop(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.Filled.KeyboardArrowDown, "Back to the player") }
        Text(title, Modifier.weight(1f).padding(end = 48.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The playing cover with the ones before and after peeking in at the sides. */
@UnstableApi
@Composable
private fun Covers(playing: Playing, byPath: Map<String, Track>, model: MusicViewModel, modifier: Modifier) {
    val shift = remember { Animatable(0f) }
    BoxWithConstraints(modifier.skipSwipe(model, shift), contentAlignment = Alignment.Center) {
        val big = minOf(maxWidth - 56.dp, maxHeight - CurodavSpacing.Lg)
        val side = big * 0.88f
        val step = with(LocalDensity.current) { (big / 2 + side / 2 + CurodavSpacing.Md).roundToPx() }
        @Composable
        fun at(index: Int, slot: Int) {
            val path = playing.queue.getOrNull(index) ?: return
            val width = if (slot == 0) big else side
            // The three are wider than the screen together, so the side ones keep their size and hang over the edges.
            Art(byPath[path], Modifier.offset { IntOffset(slot * step + shift.value.roundToInt(), 0) }.requiredWidth(width), 1000, MaterialTheme.shapes.extraLarge)
        }
        at(playing.before, -1)
        at(playing.after, 1)
        at(playing.index, 0)
    }
}

/** Time, seek bar and the five transport buttons: the one set of controls of the player and the lyrics screen. */
@UnstableApi
@Composable
fun NowPlayingControls(playing: Playing, model: MusicViewModel, modifier: Modifier = Modifier) {
    Column(modifier) {
        var dragged by remember { mutableFloatStateOf(-1f) }
        val length = playing.duration.coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg, vertical = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            val at = if (dragged >= 0) (dragged * length).toLong() else playing.position
            Text(Music.clock(at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SeekBar(if (dragged >= 0) dragged else (playing.position.toFloat() / length).coerceIn(0f, 1f), { dragged = it },
                { model.player.seek((it * length).toLong()); dragged = -1f }, Modifier.weight(1f))
            Text(Music.clock(playing.duration), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = model.player::repeat) {
                Icon(if (playing.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat",
                    tint = if (playing.repeat != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = model.player::previous) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(32.dp)) }
            FilledIconButton(onClick = model.player::toggle, modifier = Modifier.size(76.dp)) { Icon(if (playing.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing.playing) "Pause" else "Play", Modifier.size(36.dp)) }
            IconButton(onClick = model.player::next) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(32.dp)) }
            IconButton(onClick = model.player::shuffle) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (playing.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A thick progress bar with a standing handle; a tap or a drag seeks. */
@Composable
internal fun SeekBar(fraction: Float, onDrag: (Float) -> Unit, onDone: (Float) -> Unit, modifier: Modifier = Modifier) {
    val done = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.surfaceContainerHighest
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDone)
    Canvas(modifier.height(44.dp)
        .semantics { contentDescription = "Position"; progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(fraction, 0f..1f); setProgress { end(it); true } }
        // The bar takes the finger from the first touch: a thumb that dips while sliding would otherwise pull the player down.
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                var last = at(down.position.x)
                drag(last)
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    if (!change.pressed) break
                    last = at(change.position.x)
                    drag(last)
                }
                end(last)
            }
        }) {
        val high = 14.dp.toPx(); val gap = 5.dp.toPx(); val handle = 4.dp.toPx()
        val x = (size.width * fraction).coerceIn(handle / 2, size.width - handle / 2)
        val top = (size.height - high) / 2
        val round = CornerRadius(high / 2)
        if (x - gap > 0) drawRoundRect(done, Offset(0f, top), Size(x - gap, high), round)
        if (size.width - x - gap > 0) drawRoundRect(rest, Offset(x + gap, top), Size(size.width - x - gap, high), round)
        drawRoundRect(done, Offset(x - handle / 2, 0f), Size(handle, size.height), CornerRadius(handle / 2))
    }
}

private val RowHeight = 58.dp

/** What is next, in order: drag a song by its handle, swipe it away, keep the lot as a playlist or clear it. */
@OptIn(ExperimentalMaterial3Api::class)
@UnstableApi
@Composable
private fun QueueView(playing: Playing, byPath: Map<String, Track>, model: MusicViewModel, back: () -> Unit, removed: (Int, String) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    var from by remember { mutableIntStateOf(-1) }
    var moved by remember { mutableFloatStateOf(0f) }
    val height = with(LocalDensity.current) { RowHeight.toPx() }
    val list = rememberLazyListState(playing.index.coerceAtLeast(0))
    // Each row is known by its song and how often that song came before, so rows keep their identity as they move.
    val keys = remember(playing.queue) { val seen = HashMap<String, Int>(); playing.queue.map { path -> val n = seen.getOrDefault(path, 0); seen[path] = n + 1; "$n:$path" } }
    val queue by rememberUpdatedState(playing.queue)
    val left = remember(playing.queue, playing.index, byPath) { playing.queue.drop(playing.index).sumOf { byPath[it]?.duration ?: 0.0 } / 60 }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        PanelTop("Up next", back)
        Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
            Text("${playing.queue.size} songs · ${left.toInt()} min left", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ naming = true }) { Text("Save") }
            TextButton({ model.player.stop() }) { Text("Clear") }
        }
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PageEnd) {
            itemsIndexed(playing.queue, key = { i, _ -> keys[i] }) { i, path ->
                // The row the dragged one would land on, and the rows making room for it.
                val to = if (from < 0) -1 else (from + (moved / height).roundToInt()).coerceIn(0, playing.queue.lastIndex)
                val shift = when { from < 0 -> 0f; i == from -> moved; i in (from + 1)..to -> -height; i in to until from -> height; else -> 0f }
                val dismiss = rememberSwipeToDismissBoxState()
                LaunchedEffect(dismiss.currentValue) { if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) { removed(i, path); model.player.remove(i) } }
                val track = byPath[path]
                Box(Modifier.zIndex(if (i == from) 1f else 0f).offset { IntOffset(0, shift.roundToInt()) }) {
                    SwipeToDismissBox(dismiss, backgroundContent = {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = CurodavSpacing.Xl),
                            contentAlignment = if (dismiss.dismissDirection == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd) { Icon(Icons.Filled.Delete, "Remove") }
                    }) {
                        Surface(color = if (i == from) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.background, modifier = Modifier.height(RowHeight)) {
                            Line(track?.title ?: path, if (i == playing.index) "Now playing" else track?.artist.orEmpty(), { model.player.jump(i) }, { Art(track, Modifier.size(42.dp), 120, MaterialTheme.shapes.small) },
                                current = i == playing.index, trailing = {
                                    Icon(Icons.Filled.DragHandle, "Drag to move", Modifier.size(48.dp).pointerInput(keys[i]) {
                                        var start = -1
                                        detectDragGestures(
                                            onDragStart = { start = queue.indices.firstOrNull { it == i } ?: -1; from = start; moved = 0f },
                                            onDragEnd = {
                                                val target = (start + (moved / height).roundToInt()).coerceIn(0, queue.lastIndex)
                                                if (start >= 0 && target != start) model.player.move(start, target)
                                                from = -1; moved = 0f
                                            },
                                            onDragCancel = { from = -1; moved = 0f },
                                        ) { change, drag -> change.consume(); moved += drag.y }
                                    }.padding(CurodavSpacing.Md), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                })
                        }
                    }
                }
            }
        }
    }
    if (naming) NameDialog("Save the queue as a playlist", "", { naming = false }) { model.create(it, playing.queue); naming = false }
}

/** The sleep timer: how long, or to the end of the song, and whether a timer lets the last song finish. */
@UnstableApi
@Composable
fun SleepSheet(onDismiss: () -> Unit) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(500); now = System.currentTimeMillis() } }
    var at by remember { mutableStateOf(PlaybackService.sleepAt) }
    var after by remember { mutableStateOf(PlaybackService.sleepAfterTrack) }
    var finish by remember { mutableStateOf(PlaybackService.finishSong) }
    var chosen by remember { mutableStateOf<Int?>(null) }
    var custom by remember { mutableStateOf<String?>(null) }
    fun set(minutes: Int) {
        PlaybackService.sleepAfterTrack = minutes == -1
        PlaybackService.sleepAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0
        at = PlaybackService.sleepAt; after = PlaybackService.sleepAfterTrack; chosen = minutes; now = System.currentTimeMillis()
    }
    CurodavSheet("Sleep timer", onDismiss) {
        val status = when { at > now -> "Stops in ${Music.clock(at - now + 999)}"; after -> "Stops after this song"; else -> "Off" }
        Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        listOf(0 to "Off", 15 to "15 minutes", 30 to "30 minutes", 45 to "45 minutes", 60 to "1 hour", -1 to "End of this song").forEach { (minutes, name) ->
            val on = when { minutes == 0 -> at <= now && !after; minutes == -1 -> after && at <= now; else -> chosen == minutes && at > now }
            Row(Modifier.fillMaxWidth().clickable { set(minutes) }.padding(vertical = CurodavSpacing.Sm), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f)); RadioButton(on, { set(minutes) })
            }
        }
        val typed = custom
        if (typed == null) TextButton({ custom = "" }) { Text("Custom time") }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Md)) {
            OutlinedTextField(typed, { custom = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), label = { Text("Minutes") }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            CurodavButton("Start", { typed.toIntOrNull()?.let(::set); custom = null }, enabled = (typed.toIntOrNull() ?: 0) > 0)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Finish the last song", Modifier.weight(1f))
            Switch(finish, { finish = it; PlaybackService.finishSong = it })
        }
        Spacer(Modifier.height(CurodavSpacing.Xl))
    }
}

/** Ten bands, presets, and even loudness. */
@UnstableApi
@Composable
fun EqualiserPage(state: MusicState, model: MusicViewModel, back: () -> Unit) {
    val settings = state.settings
    Column(Modifier.fillMaxSize()) {
        PageTitle("Equaliser", back) { Switch(settings.equalizer, model::equalizer, Modifier.padding(end = CurodavSpacing.Lg)) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = CurodavSpacing.Xl * 2)) {
            val preset = Bands.presets.entries.firstOrNull { it.value == settings.bands }?.key
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CurodavSpacing.Lg), horizontalArrangement = Arrangement.spacedBy(CurodavSpacing.Sm)) {
                if (preset == null) FilterChip(true, {}, { Text("Custom") })
                Bands.presets.keys.forEach { name -> FilterChip(preset == name, { model.bands(Bands.presets.getValue(name)) }, { Text(name) }) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Sm, vertical = CurodavSpacing.Lg)) {
                Bands.frequencies.forEachIndexed { i, frequency ->
                    val value = settings.bands.getOrElse(i) { 0f }
                    key(frequency) {
                        var dragged by remember(value) { mutableFloatStateOf(value) }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Slider(dragged, { dragged = it }, enabled = settings.equalizer, valueRange = -Bands.MAX..Bands.MAX,
                                onValueChangeFinished = { model.bands(Bands.frequencies.indices.map { j -> if (j == i) dragged else settings.bands.getOrElse(j) { 0f } }) },
                                modifier = Modifier.height(240.dp).upright().semantics { contentDescription = "$frequency hertz" },
                                colors = SliderDefaults.colors())
                            Text(if (frequency >= 1000) "${frequency / 1000}k" else "$frequency", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = CurodavSpacing.Lg), verticalAlignment = Alignment.CenterVertically) {
                Text("±${Bands.MAX.toInt()} dB", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton({ model.bands(Bands.flat) }, enabled = settings.equalizer) { Text("Reset") }
            }
            SectionTitle("Loudness")
            CurodavSwitchRow("Even loudness", settings.replayGain, model::replayGain, "ReplayGain, when the files carry it")
        }
    }
}

/** Lays a slider on its end, low at the bottom. */
private fun Modifier.upright() = rotate(-90f).layout { measurable, constraints ->
    val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(constraints.maxHeight, constraints.maxWidth.coerceAtMost(48.dp.roundToPx())))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place((constraints.maxWidth - placeable.width) / 2, (constraints.maxHeight - placeable.height) / 2) }
}

