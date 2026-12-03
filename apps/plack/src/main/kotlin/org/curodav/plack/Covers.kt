package org.curodav.plack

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
import coil3.request.crossfade
import coil3.compose.AsyncImage
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import org.curodav.design.CurodavCover
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.MediaItem
import org.curodav.sdk.coverUrl

/** Covers come from the server with the token and are kept on the phone, so walls show without a connection. */
class Covers(val loader: ImageLoader, val client: CurodavClient)

val LocalCovers = staticCompositionLocalOf<Covers?> { null }

fun covers(context: Context, client: CurodavClient): Covers {
    val server = client.coverUrl("x", "", 0).substringBefore("/api/v1/")
    val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        // The token goes to this server only, also if a request is sent elsewhere.
        val own = request.url.toString().startsWith("$server/")
        chain.proceed(if (own) request.newBuilder().header("Authorization", client.authorization).build() else request)
    }.followRedirects(false).build()
    val loader = ImageLoader.Builder(context.applicationContext)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .diskCache { DiskCache.Builder().directory(context.cacheDir.resolve("covers")).maxSizeBytes(256L * 1024 * 1024).build() }
        // Covers fade in briefly instead of popping in while a wall scrolls.
        .crossfade(org.curodav.design.CurodavMotion.Medium)
        .build()
    return Covers(loader, client)
}

@Composable
fun Cover(item: MediaItem, modifier: Modifier = Modifier, subtitle: String = item.authors.joinToString(", "), size: Int = 400, caption: Boolean = true, onClick: () -> Unit) {
    val covers = LocalCovers.current
    val progress = item.read_fraction?.takeIf { it > 0.0 && it < 0.995 }?.toFloat()
    CurodavCover(item.title, modifier, subtitle, progress, ratio = if (item.verb == "listen") 1f else 2f / 3f, onClick = onClick, caption = caption,
        picture = if (covers == null || item.cover.isEmpty()) null else {
            { AsyncImage(covers.client.coverUrl(item.uid, item.cover, size), null, covers.loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        },
        placeholder = { Drawn(item) })
}

/** Dark enough for white words; the same title always gets the same one. */
private val Cloths = listOf(Color(0xFF7A3B2E), Color(0xFF3F4A7A), Color(0xFF2F5F6F), Color(0xFF4F6742), Color(0xFF6A4A6F), Color(0xFF7A5A24), Color(0xFF45505A))

/** The cover of an entry without a picture: a spine, its title and who made it. */
@Composable
private fun Drawn(item: MediaItem) {
    val cloth = Cloths[Math.floorMod(item.title.hashCode(), Cloths.size)]
    BoxWithConstraints(Modifier.fillMaxSize().background(cloth)) {
        val small = maxWidth < 72.dp
        Box(Modifier.fillMaxHeight().width(if (small) 4.dp else 8.dp).background(Color.Black.copy(alpha = 0.25f)))
        Column(Modifier.fillMaxSize().padding(start = if (small) 8.dp else 18.dp, end = if (small) 4.dp else 10.dp, top = if (small) 6.dp else 14.dp, bottom = if (small) 4.dp else 10.dp),
            verticalArrangement = Arrangement.SpaceBetween) {
            Text(item.title, color = Color.White, style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (!small) Text(item.authors.firstOrNull() ?: item.kind_name, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
