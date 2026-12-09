package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A subtitle beside a video (`file-0`) or inside it (`track-2`). */
@Serializable
data class VideoSubtitle(val id: String, val label: String = "")

/**
 * One film or episode in the server's Videos folder (`/api/v1/media/videos`). `entry` is the uid of the Library entry it
 * belongs to, or "". `play`: direct, repack (the server can repackage it once) or unsupported. Times are seconds.
 */
@Serializable
data class VideoFile(
    val id: Int, val kind: String = "film", val title: String = "", val show: String = "", val season: Int = 0, val episode: Int = 0,
    val year: String = "", val duration: Double = 0.0, val position: Double = 0.0, val watched: Boolean = false, val play: String = "direct",
    val entry: String = "", val version: Long = 0, val subtitles: List<VideoSubtitle> = emptyList(), val state: String = "",
)

@Serializable
private data class VideoList(val items: List<VideoFile> = emptyList())

@Serializable
private data class VideoState(val state: String = "")

/** The films and episodes of one Library entry; every video when [entry] is empty. */
suspend fun CurodavClient.videos(entry: String = ""): List<VideoFile> =
    check(http.get(url("media/videos")) { authorize(this); if (entry.isNotEmpty()) parameter("entry", entry) }).body<VideoList>().items

/** One video with `state`: ready, running, none, or why preparing failed. */
suspend fun CurodavClient.video(id: Int): VideoFile = check(http.get(url("media/videos/$id")) { authorize(this) }).body()

/** Asks the server to repackage a file once; answers the state. */
suspend fun CurodavClient.prepareVideo(id: Int): String = check(http.post(url("media/videos/$id/prepare")) { authorize(this) }).body<VideoState>().state

/** Where the file streams from (Range requests work); [original] sends it as it is, for players that open MKV. Needs [authorization]. */
fun CurodavClient.videoUrl(id: Int, original: Boolean): String = url("media/videos/$id/file") + if (original) "?original=true" else ""

fun CurodavClient.videoSubtitleUrl(id: Int, which: String): String = url("media/videos/$id/subtitles/$which")

fun CurodavClient.videoPosterUrl(id: Int): String = url("media/videos/$id/poster")

/** Keeps where playback stopped; playing to the end marks the Library entry on. */
suspend fun CurodavClient.saveVideoPlace(id: Int, position: Double, duration: Double): VideoFile =
    check(http.put(url("media/videos/$id/place")) {
        authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { put("position", position); put("duration", duration) }.toString())
    }).body()

suspend fun CurodavClient.setVideoWatched(id: Int, watched: Boolean): VideoFile =
    check(http.put(url("media/videos/$id/place")) {
        authorize(this); contentType(ContentType.Application.Json); setBody(buildJsonObject { put("watched", watched) }.toString())
    }).body()
