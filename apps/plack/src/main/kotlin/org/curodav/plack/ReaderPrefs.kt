package org.curodav.plack

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** How books look, kept on this phone. */
@Serializable
data class BookPrefs(
    val theme: String = "app", val font: String = "serif", val size: Int = 18, val line: Float = 1.45f, val margin: Int = 24,
    val justify: Boolean = true, val hyphenate: Boolean = true, val paged: Boolean = true, val volumeKeys: Boolean = true,
    val keepOn: Boolean = true, val brightness: Float = -1f,
)

/** How comics and PDFs look; the reading mode is kept per series, the rest for all. */
@Serializable
data class ComicPrefs(
    val scale: String = "screen", val background: String = "black", val pageNumber: Boolean = true, val crop: Boolean = false,
    val volumeKeys: Boolean = true, val keepOn: Boolean = true, val modes: Map<String, String> = emptyMap(),
)

private val json = Json { ignoreUnknownKeys = true }

/** A setting object read once and written on every change. */
class Stored<T>(private val context: Context, private val key: String, private val serializer: KSerializer<T>, fallback: T) {
    private val prefs = context.getSharedPreferences("curodav_reader", Context.MODE_PRIVATE)
    private val state: MutableState<T> = mutableStateOf(
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() } ?: fallback)
    var value: T
        get() = state.value
        set(next) { state.value = next; prefs.edit().putString(key, json.encodeToString(serializer, next)).apply() }
}

@Composable
fun rememberBookPrefs(): Stored<BookPrefs> {
    val context = LocalContext.current.applicationContext
    return remember { Stored(context, "book", BookPrefs.serializer(), BookPrefs()) }
}

@Composable
fun rememberComicPrefs(): Stored<ComicPrefs> {
    val context = LocalContext.current.applicationContext
    return remember { Stored(context, "comic", ComicPrefs.serializer(), ComicPrefs()) }
}
