package org.curodav.sdk

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CurodavClientTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun listFilesSendsTheTokenAndReadsFolders() = runTest {
        var auth = ""; var query = ""
        val engine = MockEngine { request ->
            auth = request.headers[HttpHeaders.Authorization] ?: ""
            query = request.url.encodedQuery
            respond("""{"path":"Home","can_add":true,"can_add_folder":false,"items":[{"name":"a.txt","path":"Home/a.txt","type":"file","size":3,"extra":"ignored"}]}""", HttpStatusCode.OK, json)
        }
        val listing = CurodavClient(Connection("https://example.org/", "cdv_x"), engine).listFiles("Home")
        assertEquals("Bearer cdv_x", auth)
        assertEquals("path=Home", query)
        assertTrue(listing.can_add)
        assertTrue(!listing.canAddFolder)
        assertEquals("a.txt", listing.items.single().name)
        assertTrue(!listing.items.single().isFolder)
    }

    @Test
    fun errorsBecomeApiExceptionsWithTheStatus() = runTest {
        val engine = MockEngine { respond("""{"detail":{"error":"not_found"}}""", HttpStatusCode.NotFound, json) }
        try {
            CurodavClient(Connection("https://example.org", "t"), engine).readText("missing")
            fail("expected an ApiException")
        } catch (e: ApiException) {
            assertEquals(404, e.status)
        }
    }

    @Test
    fun downloadWritesTheFileAndLeavesNothingWhenItFails() = runTest {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val big = ByteArray(3_000_000) { (it % 251).toByte() }
        val ok = CurodavClient(Connection("https://example.org", "t"), MockEngine { respond(big, HttpStatusCode.OK) })
        ok.download("Home/v.mp4", java.io.File(dir, "v.mp4"))
        assertTrue(java.io.File(dir, "v.mp4").readBytes().contentEquals(big))
        val broken = CurodavClient(Connection("https://example.org", "t"), MockEngine { respond("{}", HttpStatusCode.NotFound, json) })
        try { broken.download("Home/w.mp4", java.io.File(dir, "w.mp4")); fail("expected an ApiException") } catch (_: ApiException) {}
        assertEquals(listOf("v.mp4"), dir.list()!!.toList())
        dir.deleteRecursively()
    }
}
