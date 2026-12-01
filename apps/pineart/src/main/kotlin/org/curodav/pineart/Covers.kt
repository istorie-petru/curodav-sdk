package org.curodav.pineart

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
        })
}
