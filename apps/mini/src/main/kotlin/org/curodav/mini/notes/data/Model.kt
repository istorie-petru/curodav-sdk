package org.curodav.mini.notes.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import org.curodav.sdk.NoteMeta

/**
 * A note as the phone holds it. `dirty` names what the server has not received; `base` is the server revision the text
 * was last read at; `edits` counts changes, so an answer to an older send never overwrites newer typing.
 */
@Serializable
data class Note(
    val meta: NoteMeta,
    val blocks: JsonArray = JsonArray(emptyList()),
    val properties: Map<String, String> = emptyMap(),
    val sources: List<String> = emptyList(),
    val base: String = "",
    val dirty: Set<String> = emptySet(),
    /** Made on this phone and not yet on the server. */
    val fresh: Boolean = false,
    val edits: Int = 0,
    /** The body has been read from the server or written here. */
    val loaded: Boolean = false,
    /** Why the last send was refused; the text stays here. */
    val problem: String = "",
) {
    val uid get() = meta.uid

    fun change(vararg fields: String, with: Note.() -> Note): Note = with().let { it.copy(dirty = it.dirty + fields, edits = edits + 1, problem = "") }
}
