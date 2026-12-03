package org.curodav.mini.files

import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.curodav.sdk.ApiException
import org.curodav.sdk.FileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileQueueTest {
    private fun dir() = File.createTempFile("files-queue", "").also { it.delete() }
    private fun file(path: String, size: Long = 1) = FileItem(path.substringAfterLast('/'), path, "file", size, can_change = true)
    private fun folder(path: String) = FileItem(path.substringAfterLast('/'), path, "folder", can_change = true)

    private class Fake : FileServer {
        val calls = mutableListOf<String>()
        var down = false
        var missing = emptySet<String>()
        var taken = emptySet<String>()
        private fun up() { if (down) throw IOException("down") }
        override suspend fun newFolder(parent: String, name: String) { up(); if ("$parent/$name" in taken) throw ApiException(409, "taken"); calls += "mkdir $parent/$name" }
        override suspend fun rename(path: String, name: String) { up(); if (path in missing) throw ApiException(404, "gone"); calls += "rename $path $name" }
        override suspend fun move(path: String, to: String) { up(); if (path in missing) throw ApiException(404, "gone"); calls += "move $path $to" }
        override suspend fun delete(path: String) { up(); if (path in missing) throw ApiException(404, "gone"); calls += "delete $path" }
        override suspend fun upload(folder: String, name: String, bytes: ByteArray, mime: String) { up(); calls += "upload $folder/$name ${bytes.size}" }
    }

    @Test fun waitingChangesShowOverTheFolder() {
        val ops = listOf(
            FileOp("1", FileOp.MKDIR, "Home/Documents", "Conferinta"),
            FileOp("2", FileOp.UPLOAD, "Home/Documents", "a.txt", "s", size = 5),
            FileOp("3", FileOp.RENAME, "Home/Documents/old.txt", "new.txt"),
            FileOp("4", FileOp.DELETE, "Home/Documents/gone.txt"),
            FileOp("5", FileOp.MOVE, "Home/Documents/mv.txt", "Home/Documents/Taxe", itemType = "file"),
        )
        val server = listOf(file("Home/Documents/old.txt"), file("Home/Documents/gone.txt"), file("Home/Documents/mv.txt"), folder("Home/Documents/Taxe"))
        val here = FileOps.overlay("Home/Documents", server, ops).map { it.name }
        assertEquals(listOf("Taxe", "Conferinta", "a.txt", "new.txt"), here)
        // The moved file shows in its new folder, and is gone from the old one.
        val there = FileOps.overlay("Home/Documents/Taxe", emptyList(), ops).map { it.path }
        assertEquals(emptyList<String>(), there.filter { it != "Home/Documents/Taxe/mv.txt" })
        assertEquals(listOf("Home/Documents/Taxe/mv.txt"), there)
    }

    @Test fun anUploadWithATakenNameShowsAsKeptBoth() {
        val here = FileOps.overlay("Home/Documents", listOf(file("Home/Documents/a.txt")), listOf(FileOp("1", FileOp.UPLOAD, "Home/Documents", "a.txt", "s")))
        assertEquals(listOf("a.txt", "a (2).txt"), here.map { it.name })
    }

    @Test fun changesAreSentInOrderAndTheStagedCopyGoes() = runTest {
        val q = FileQueue(dir())
        q.add(FileOp("1", FileOp.MKDIR, "Home/Documents", "Work"))
        q.addUpload("Home/Documents/Work", "plan.txt", "step one".toByteArray(), "text/plain")
        q.add(FileOp("3", FileOp.RENAME, "Home/Documents/x.txt", "y.txt"))
        val server = Fake()
        assertEquals(3, q.send(server))
        assertEquals(listOf("mkdir Home/Documents/Work", "upload Home/Documents/Work/plan.txt 8", "rename Home/Documents/x.txt y.txt"), server.calls)
        assertTrue(q.ops.value.isEmpty())
    }

    @Test fun nothingIsSentWithoutANetworkAndUploadsWaitForWifi() = runTest {
        val q = FileQueue(dir())
        q.add(FileOp("1", FileOp.MKDIR, "Home/Documents", "Work"))
        q.addUpload("Home/Documents", "big.bin", ByteArray(3), "")
        q.add(FileOp("3", FileOp.DELETE, "Home/Documents/x"))
        val server = Fake()
        assertEquals(2, q.send(server, uploads = { false }))
        assertEquals(listOf("mkdir Home/Documents/Work", "delete Home/Documents/x"), server.calls)
        assertEquals(listOf(FileOp.UPLOAD), q.ops.value.map { it.kind })
        server.down = true
        try { q.send(server); assertFalse("a down server must not look sent", true) } catch (e: IOException) { }
        assertEquals(1, q.ops.value.size)
        server.down = false
        assertEquals(1, q.send(server))
    }

    @Test fun somethingGoneFromTheServerKeepsTheChangeWithTheReasonAndADeletionOfItIsDone() = runTest {
        val q = FileQueue(dir())
        val server = Fake().apply { missing = setOf("Home/Documents/a", "Home/Documents/b"); taken = setOf("Home/Documents/Work") }
        q.add(FileOp("1", FileOp.RENAME, "Home/Documents/a", "c"))
        q.add(FileOp("2", FileOp.DELETE, "Home/Documents/b"))
        q.add(FileOp("3", FileOp.MKDIR, "Home", "Documents/Work".substringAfter('/')).copy(path = "Home/Documents", arg = "Work"))
        q.send(server)
        assertEquals(listOf("1" to "No longer on the server"), q.ops.value.map { it.id to it.problem })
        q.discard("1")
        assertTrue(q.ops.value.isEmpty())
    }
}
