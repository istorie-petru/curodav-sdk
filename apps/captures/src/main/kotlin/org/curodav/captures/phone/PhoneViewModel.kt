package org.curodav.captures.phone

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.curodav.captures.data.BackupStore
import org.curodav.captures.data.Local
import org.curodav.captures.data.LocalFolder
import org.curodav.captures.data.LocalMedia
import org.curodav.captures.data.Logic
import org.curodav.sdk.ConnectionStore
import org.curodav.sdk.CurodavClient
import org.curodav.sdk.knownCaptures

/** The phone's own pictures. [folder] is the chip chosen ("" for all, [NOT_BACKED_UP] for what backup has not sent). */
data class PhoneState(
    val allowed: Boolean = false,
    val loading: Boolean = false,
    val media: List<LocalMedia> = emptyList(),
    val folders: List<LocalFolder> = emptyList(),
    val folder: String = "",
) {
    companion object { const val NOT_BACKED_UP = "\u0000waiting" }
}

class PhoneViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(PhoneState(allowed = Local.allowed(app)))
    val state = _state.asStateFlow()
    val backup = BackupStore.of(app)

    // New pictures appear while the app is open.
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = reload()
    }

    init {
        val resolver = app.contentResolver
        runCatching {
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        }
        reload()
    }

    /** After the permission answer, or when the phone's pictures changed. */
    fun reload() {
        val context = getApplication<Application>()
        val allowed = Local.allowed(context)
        _state.update { it.copy(allowed = allowed, loading = allowed && it.media.isEmpty()) }
        if (!allowed) return
        viewModelScope.launch {
            val media = withContext(Dispatchers.IO) { Local.media(context) }
            _state.update { it.copy(media = media, folders = Local.folders(media), loading = false) }
        }
    }

    fun folder(id: String) = _state.update { it.copy(folder = if (it.folder == id) "" else id) }

    /**
     * The last check before offering to remove phone copies: every candidate is read and hashed again now, and the server is asked
     * whether it holds exactly that file. Only those it confirms, unchanged since backup, come back; anything else stays untouched.
     */
    suspend fun checkRemovable(candidates: List<LocalMedia>, progress: (Int) -> Unit): List<LocalMedia> = withContext(Dispatchers.IO) {
        val context = getApplication<Application>()
        val connection = ConnectionStore(context).load() ?: return@withContext emptyList()
        val fresh = HashMap<String, String>()
        candidates.forEachIndexed { i, item ->
            Local.sha256(context, item)?.let { fresh[item.hashKey] = it }
            if (i % 10 == 0) progress(i)
        }
        val client = CurodavClient(connection)
        try {
            val known = fresh.values.distinct().chunked(5000).flatMap { client.knownCaptures(it).keys }.toSet()
            Logic.confirmedRemovable(candidates, backup.flow.value.hashes, fresh, known)
        } finally { client.close() }
    }

    /** After Android trashed or deleted phone copies: never anything on the server. */
    fun deleted() = reload()

    override fun onCleared() { runCatching { getApplication<Application>().contentResolver.unregisterContentObserver(observer) } }
}
