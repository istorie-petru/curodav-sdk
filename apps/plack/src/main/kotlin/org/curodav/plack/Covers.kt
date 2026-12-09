package org.curodav.plack

import org.curodav.design.curodavImageLoader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import org.curodav.design.CurodavCover
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.MediaItem
import org.curodav.sdk.coverUrl

/** Covers come from the server with the token and are kept on the phone, so walls show without a connection. */
class Covers(val loader: ImageLoader, val client: CurodavClient)

val LocalCovers = staticCompositionLocalOf<Covers?> { null }

fun covers(context: Context, client: CurodavClient): Covers =
    Covers(curodavImageLoader(context, client.coverUrl("x", "", 0).substringBefore("/api/v1/"), { client.authorization }), client)

@Composable
fun Cover(item: MediaItem, modifier: Modifier = Modifier, subtitle: String = item.authors.joinToString(", "), size: Int = 400, caption: Boolean = true, onClick: () -> Unit) {
    val covers = LocalCovers.current
    val progress = item.read_fraction?.takeIf { it > 0.0 && it < 0.995 }?.toFloat()
    CurodavCover(item.title, modifier, subtitle, progress, ratio = if (item.verb == "listen") 1f else 2f / 3f, onClick = onClick, caption = caption,
        picture = if (covers == null || item.cover.isEmpty()) null else {
            { AsyncImage(covers.client.coverUrl(item.uid, item.cover, size), null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        })
}
