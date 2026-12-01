package org.curodav.sdk

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun readsTheCatalogueAndSendsTheToken() = runTest {
        var token = ""
        val client = CurodavClient(Connection("http://s", "cdv_x"), MockEngine { request ->
            token = request.headers[HttpHeaders.Authorization] ?: ""
            respond("""{"items":[{"uid":"a","type":"book","title":"T","files":[{"edition":"e","format":"EPUB"}],"read_fraction":null,"extra":1}]}""", headers = json)
        })
        val item = client.mediaItems().single()
        assertEquals("Bearer cdv_x", token)
        assertEquals("EPUB", item.files.single().format)
    }

    @Test
    fun aDownloadArrivesWhole() = runTest {
        val client = CurodavClient(Connection("http://s", "t"), MockEngine { respond("bytes") })
        val target = File.createTempFile("book", ".epub").also { it.delete() }
        client.downloadBook("a", BookFile("e", "EPUB"), target)
        assertEquals("bytes", target.readText())
        assertTrue(!File(target.path + ".part").exists())
        target.delete()
    }
}
