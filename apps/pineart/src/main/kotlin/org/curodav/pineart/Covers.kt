package org.curodav.pineart

import org.curodav.design.curodavImageLoader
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

/** In NSFW mode (`private`) pictures are kept in memory only, never on the phone's storage. */
fun covers(context: Context, client: CurodavClient, private: Boolean = false): Covers =
    Covers(curodavImageLoader(context, client.coverUrl("x", "", 0).substringBefore("/api/v1/"), { client.authorization }, disk = !private), client)

@Composable
fun Cover(item: MediaItem, modifier: Modifier = Modifier, subtitle: String = item.authors.joinToString(", "), size: Int = 400, caption: Boolean = true, onClick: () -> Unit) {
    val covers = LocalCovers.current
    val progress = item.read_fraction?.takeIf { it > 0.0 && it < 0.995 }?.toFloat()
    CurodavCover(item.title, modifier, subtitle, progress, ratio = if (item.verb == "listen") 1f else 2f / 3f, onClick = onClick, caption = caption,
        picture = if (covers == null || item.cover.isEmpty()) null else {
            { AsyncImage(covers.client.coverUrl(item.uid, item.cover, size), null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        })
}
