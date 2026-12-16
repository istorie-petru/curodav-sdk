package org.curodav.sdk

import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put

/** One track of the music folder. `path` names it for good; `id` is the server's present number for streaming it. */
@Serializable
data class Track(
    val id: Int, val path: String, val title: String = "", val artist: String = "", val albumartist: String = "", val album: String = "",
    val track: Int = 0, val disc: Int = 0, val date: String = "", val genre: String = "", val duration: Double = 0.0, val added_at: String = "",
    val has_cover: Boolean = false, val version: Long = 0, val plays: Int = 0, val last_played: String? = null, val favourite: Boolean = false,
)

@Serializable
data class TrackList(
    val items: List<Track> = emptyList(), val scannable: Boolean = false, val moved: Map<String, String> = emptyMap(),
    /** Artists with a picture of their own (artist.jpg in their folder, set on the web), each with the picture's time. */
    val artist_pictures: Map<String, Long> = emptyMap(),
)

/** What a smart playlist picks by; empty fields do not narrow. */
@Serializable
data class Rules(
    val artist: String? = null, val genre: String? = null, val year_from: Int? = null, val year_to: Int? = null, val favourite: Boolean? = null,
    val min_plays: Int? = null, val added_days: Int? = null, val order: String? = null, val limit: Int? = null,
)

@Serializable
data class Playlist(val uid: String, val name: String, val description: String = "", val rules: Rules? = null, val picture: String = "", val tracks: List<String> = emptyList())

/** A collection the server makes from listening; `since` is the first day it counts. */
@Serializable
data class Collection(val key: String, val name: String, val since: String = "", val tracks: List<String> = emptyList())

@Serializable
data class Playlists(val items: List<Playlist> = emptyList(), val collections: List<Collection> = emptyList())

@Serializable
data class Lyrics(val synced: String = "", val plain: String = "", val source: String = "", val online: Boolean = false)

@Serializable
data class Play(val uid: String, val path: String, val at: String, val day: String, val seconds: Int)

@Serializable
data class Ranked(val path: String = "", val title: String = "", val artist: String = "", val album: String = "", val plays: Int = 0, val seconds: Int = 0)

@Serializable
data class ListeningStats(val plays: Int = 0, val seconds: Int = 0, val days: Int = 0, val songs: List<Ranked> = emptyList(), val artists: List<Ranked> = emptyList(), val albums: List<Ranked> = emptyList())

private fun io.ktor.client.request.HttpRequestBuilder.json(body: JsonObject) { contentType(ContentType.Application.Json); setBody(body.toString()) }

private fun CurodavClient.music(tail: String) = url("media/music/$tail")

suspend fun CurodavClient.tracks(): List<Track> = trackIndex().items

/** The index with `moved`: old path to present path of songs renamed on the server, so kept downloads and lists follow. */
suspend fun CurodavClient.trackIndex(): TrackList = check(http.get(music("tracks")) { authorize(this) }).body()

fun CurodavClient.streamUrl(track: Track) = url("media/music/tracks/${track.id}/stream") + "?v=${track.version}"

fun CurodavClient.trackCoverUrl(track: Track, size: Int = 400) = url("media/music/tracks/${track.id}/cover") + "?size=$size&v=${track.version}"

/** An artist's own picture; `version` is the time from [TrackList.artist_pictures], so a changed picture is fetched again. */
fun CurodavClient.artistPictureUrl(name: String, version: Long) =
    url("media/music/artists/picture") + "?name=" + java.net.URLEncoder.encode(name, "UTF-8") + "&v=$version"

fun CurodavClient.playlistPictureUrl(playlist: Playlist) = url("media/music/playlists/${playlist.uid}/picture") + "?v=${playlist.picture}"

suspend fun CurodavClient.downloadTrack(track: Track, target: File) {
    http.prepareGet(streamUrl(track)) { authorize(this) }.execute { response ->
        check(response)
        withContext(Dispatchers.IO) {
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            response.bodyAsChannel().toInputStream().use { input -> part.outputStream().use { input.copyTo(it) } }
            if (!part.renameTo(target)) throw java.io.IOException("Could not keep the track")
        }
    }
}

suspend fun CurodavClient.lyrics(track: Track, again: Boolean = false): Lyrics =
    check(http.get(music("tracks/${track.id}/lyrics")) { authorize(this); parameter("again", again) }).body()

@Serializable
data class LyricsOnline(val online: Boolean = false)

/** Whether the server may ask for lyrics online; a server older than 5.1.6 cannot say. */
suspend fun CurodavClient.lyricsOnlineState(): Boolean = check(http.get(music("lyrics-online")) { authorize(this) }).body<LyricsOnline>().online

suspend fun CurodavClient.setLyricsOnline(on: Boolean) { check(http.put(music("lyrics-online")) { authorize(this); json(buildJsonObject { put("on", on) }) }) }

suspend fun CurodavClient.sendPlays(plays: List<Play>) {
    check(http.post(music("plays")) {
        authorize(this)
        json(buildJsonObject { put("plays", buildJsonArray { plays.forEach { p -> add(buildJsonObject { put("uid", p.uid); put("path", p.path); put("at", p.at); put("day", p.day); put("seconds", p.seconds) }) } }) })
    })
}

suspend fun CurodavClient.setFavourite(path: String, on: Boolean) { check(http.put(music("favourites")) { authorize(this); json(buildJsonObject { put("path", path); put("on", on) }) }) }

suspend fun CurodavClient.playlists(): Playlists = check(http.get(music("playlists")) { authorize(this) }).body()

/** The fields of a playlist to set; only those given are sent. */
private fun fields(name: String?, description: String?, tracks: List<String>?, rules: Rules?) = buildJsonObject {
    name?.let { put("name", it) }
    description?.let { put("description", it) }
    tracks?.let { list -> put("tracks", buildJsonArray { list.forEach { add(it) } }) }
    rules?.let { r ->
        put("rules", buildJsonObject {
            r.artist?.let { put("artist", it) }; r.genre?.let { put("genre", it) }; r.year_from?.let { put("year_from", it) }; r.year_to?.let { put("year_to", it) }
            r.favourite?.let { put("favourite", it) }; r.min_plays?.let { put("min_plays", it) }; r.added_days?.let { put("added_days", it) }
            put("order", r.order ?: "recently_added"); r.limit?.let { put("limit", it) }
        })
    }
}

suspend fun CurodavClient.newPlaylist(uid: String, name: String, tracks: List<String>? = null, rules: Rules? = null) {
    check(http.post(music("playlists")) { authorize(this); json(JsonObject(fields(name, null, null, rules) + buildJsonObject { put("uid", uid) })) })
    if (tracks != null) changePlaylist(uid, tracks = tracks)
}

suspend fun CurodavClient.changePlaylist(uid: String, name: String? = null, description: String? = null, tracks: List<String>? = null, rules: Rules? = null) {
    check(http.patch(music("playlists/$uid")) { authorize(this); json(fields(name, description, tracks, rules)) })
}

suspend fun CurodavClient.deletePlaylist(uid: String) { check(http.delete(music("playlists/$uid")) { authorize(this) }) }

suspend fun CurodavClient.restorePlaylist(uid: String) { check(http.post(music("playlists/$uid/restore")) { authorize(this) }) }

suspend fun CurodavClient.setPlaylistPicture(uid: String, bytes: ByteArray) {
    check(http.submitFormWithBinaryData(music("playlists/$uid/picture"), formData {
        append("file", bytes, Headers.build { append(HttpHeaders.ContentType, "image/*"); append(HttpHeaders.ContentDisposition, "filename=\"picture\"") })
    }) { authorize(this); method = io.ktor.http.HttpMethod.Put })
}

suspend fun CurodavClient.listeningStats(range: String): ListeningStats = check(http.get(music("stats")) { authorize(this); parameter("range", range) }).body()
