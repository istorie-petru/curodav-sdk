package org.curodav.design

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient

/**
 * The picture loader every app uses for covers and pictures from its server: the token goes with requests to [server] only (never to a
 * redirect elsewhere), and pictures are kept in [cache] on the phone so walls show without a connection.
 */
fun curodavImageLoader(context: Context, server: String, authorization: () -> String, cache: String = "covers", maxBytes: Long = 256L * 1024 * 1024,
                       disk: Boolean = true): ImageLoader {
    val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val own = request.url.toString().startsWith("$server/")
        chain.proceed(if (own) request.newBuilder().header("Authorization", authorization()).build() else request)
    }.followRedirects(false).build()
    return ImageLoader.Builder(context.applicationContext)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        // `disk = false` keeps pictures in memory only, for those that must leave no trace on the phone (Pineart's NSFW mode).
        .diskCache { if (disk) DiskCache.Builder().directory(context.cacheDir.resolve(cache)).maxSizeBytes(maxBytes).build() else null }
        // Covers fade in briefly instead of popping in while a wall scrolls.
        .crossfade(CurodavMotion.Medium)
        .build()
}
