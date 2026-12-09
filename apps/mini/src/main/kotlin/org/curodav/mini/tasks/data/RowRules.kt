package org.curodav.mini.tasks.data

import java.time.LocalDate
import org.curodav.sdk.SpaceInfo

/** The pure rules of editing a task from its row. */
object RowRules {
    /** A new due day keeps the time the task had. */
    fun due(old: String?, day: LocalDate): String = day.toString() + (old?.takeIf { it.length > 10 }?.substring(10) ?: "")

    /** Adds or removes a tag. A task's tags are all from one space, so a tag from another space replaces them. */
    fun toggle(current: List<String>, tag: String, spaces: List<SpaceInfo>): List<String> {
        if (tag in current) return current - tag
        val space = spaces.firstOrNull { tag in it.tags } ?: return current + tag
        return current.filter { it in space.tags } + tag
    }
}
