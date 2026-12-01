package org.curodav.mini.tasks.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.curodav.sdk.ApiException
import org.curodav.sdk.Habit
import org.curodav.sdk.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTest {
    private fun fields(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { it.first to JsonPrimitive(it.second) })

    private class Fake : TaskServer {
        val tasks = mutableMapOf<String, TaskItem>()
        val days = mutableListOf<Pair<String, Double?>>()
        var down = false
        var stamp = 0
        private fun up() { if (down) throw IOException("down") }
        override suspend fun task(uid: String): TaskItem { up(); return tasks[uid] ?: throw ApiException(404, "gone") }
        override suspend fun create(fields: JsonObject): TaskItem { up(); val t = Queue.apply(TaskItem("s${++stamp}", updated_at = "v$stamp"), fields); tasks[t.uid] = t; return t }
        override suspend fun change(uid: String, fields: JsonObject): TaskItem { up(); val t = Queue.apply(task(uid), fields).copy(updated_at = "v${++stamp}"); tasks[uid] = t; return t }
        override suspend fun day(uid: String, date: String, value: Double?, note: String?): Habit { up(); days += date to value; return Habit(uid) }
    }

    private fun box() = Outbox(File.createTempFile("pending", ".json").also { it.delete() })

    @Test fun waitingChangesShowAndJoin() {
        val box = box()
        val task = TaskItem("a", "Old", updated_at = "v0")
        box.add(Op("1", Op.CHANGE, "a", fields = fields("title" to "New"), base = "v0"))
        box.add(Op("2", Op.CHANGE, "a", fields = fields("status" to "done"), base = "v9"))
        assertEquals(1, box.ops.value.size)
        assertEquals("v0", box.ops.value.single().base)
        val shown = Queue.tasks(listOf(task), box.ops.value).single()
        assertEquals("New" to "done", shown.title to shown.status)
    }

    @Test fun nothingIsLostWithoutANetwork() = runTest {
        val box = box(); val server = Fake().apply { down = true }
        box.add(Op("1", Op.NEW, "local-1", fields = fields("title" to "Call")))
        runCatching { box.send(server) }
        assertEquals(1, box.ops.value.size)
        server.down = false
        box.send(server)
        assertTrue(box.ops.value.isEmpty())
        assertEquals("Call", server.tasks.values.single().title)
        assertEquals("s1", box.resolve("local-1"))
    }

    @Test fun aTaskMadeAndTickedOfflineIsMadeOnce() = runTest {
        val box = box(); val server = Fake()
        box.add(Op("1", Op.NEW, "local-1", fields = fields("title" to "Call")))
        box.add(Op("2", Op.CHANGE, "local-1", fields = fields("status" to "done")))
        box.send(server)
        assertEquals("done", server.tasks.values.single().status)
        assertTrue(box.ops.value.isEmpty())
    }

    @Test fun aChangeOnTheServerWinsUntilTheUserSaysOtherwise() = runTest {
        val box = box(); val server = Fake()
        server.tasks["a"] = TaskItem("a", "Web title", updated_at = "v5")
        box.add(Op("1", Op.CHANGE, "a", fields = fields("title" to "Phone title"), base = "v1"))
        box.send(server)
        assertEquals("Web title", server.tasks.getValue("a").title)
        assertTrue(box.ops.value.single().problem.isNotEmpty())
        assertEquals("Web title", Queue.tasks(server.tasks.values.toList(), box.ops.value).single().title)
        box.force("1"); box.send(server)
        assertEquals("Phone title", server.tasks.getValue("a").title)
    }

    @Test fun aLostReplyIsNotAConflict() = runTest {
        val box = box(); val server = Fake()
        server.tasks["a"] = TaskItem("a", "T", status = "done", updated_at = "v5")
        box.add(Op("1", Op.CHANGE, "a", fields = fields("status" to "done"), base = "v1"))
        box.send(server)
        assertTrue(box.ops.value.isEmpty())
    }

    @Test fun habitDaysReplaceEachOtherAndShowToday() = runTest {
        val box = box(); val server = Fake()
        val habit = Habit("h", today = "2026-12-01")
        box.add(Op("1", Op.DAY, "h", date = "2026-12-01", value = 1.0))
        box.add(Op("2", Op.DAY, "h", date = "2026-12-01", value = 0.0))
        box.add(Op("3", Op.DAY, "h", date = "2026-11-30", value = 1.0))
        assertEquals(false, Queue.habit(habit, box.ops.value).done_today)
        box.send(server)
        assertEquals(listOf("2026-12-01" to 0.0, "2026-11-30" to 1.0), server.days)
    }
}
