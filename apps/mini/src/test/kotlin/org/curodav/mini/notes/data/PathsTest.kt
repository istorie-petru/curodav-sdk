package org.curodav.mini.notes.data

import org.curodav.sdk.NoteMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PathsTest {
    private fun note(title: String, space: String = "", tags: List<String> = emptyList(), week: String = "") =
        NoteMeta("u-$title", title, journal_week = week, tags = tags, space = space)

    @Test
    fun aNoteSitsWhereTheServerWritesIt() {
        assertEquals("Collections/Notes/Work/Ideas/Plan- draft-.md", Paths.path(note("Plan: draft?", "Work", listOf("research", "Ideas"))))
        assertEquals("Collections/Notes/Unfiled/Loose.md", Paths.path(note("Loose")))
        assertEquals("Collections/Notes/Work/Untitled.md", Paths.path(note("", "Work")))
        assertEquals("Collections/Notes/Journal/2026/2026-49.md", Paths.path(note("", week = "2026-49")))
    }

    @Test
    fun foldersSayWhatTheyAre() {
        assertEquals("Work › Ideas", Paths.label("Collections/Notes/Work/Ideas"))
        assertEquals("Journal 2026", Paths.label("Collections/Notes/Journal/2026"))
        assertNull(Paths.label("Home/Documents"))
        assertEquals("Space", Paths.role("Collections/Notes/Work"))
        assertEquals("Tag in Work", Paths.role("Collections/Notes/Work/Ideas"))
    }

    @Test
    fun aFileFindsItsNote() {
        val notes = listOf(note("Plan", "Work", listOf("Ideas", "Later")), note("Plan", "Home"))
        assertEquals("u-Plan", Paths.noteAt("Collections/Notes/Work/Ideas/Plan.md", notes)?.uid)
        assertEquals(notes[0], Paths.noteAt("Collections/Notes/Work/Later/Plan (2).md", notes))
        assertEquals(notes[1], Paths.noteAt("Collections/Notes/Home/Plan.md", notes))
        assertNull(Paths.noteAt("Collections/Notes/Work/Ideas/Other.md", notes))
        assertNull(Paths.noteAt("Home/Documents/Plan.md", notes))
    }
}
