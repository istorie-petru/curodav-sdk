package org.curodav.mini.notes

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** What the toolbar shows about the caret's place. */
data class EditorState(
    val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val link: String = "", val list: Boolean = false,
    val table: Boolean = false, val undo: Boolean = false, val redo: Boolean = false, val focused: Boolean = false, val selection: String = "",
)

fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
fun JsonObject.flag(key: String) = (this[key] as? JsonPrimitive)?.booleanOrNull == true
fun quoted(text: String) = JsonPrimitive(text).toString()

interface EditorEvents {
    fun ready()
    fun changed(blocks: JsonArray)
    fun state(state: EditorState)
    /** Something on the page was tapped or asked for: "loaded", "endnote", "block", "open" or "pick". */
    fun asked(what: String, data: JsonObject)
}

private const val ORIGIN = "https://notes.curodav.invalid/"

/**
 * The editor page in a web view that can reach nothing: every request is answered from the app's own files or the
 * phone's pictures, and anything else is refused. The page never sees the token.
 */
@SuppressLint("SetJavaScriptEnabled")
class EditorView(context: Context, private val events: EditorEvents, private val picture: (String) -> File?) : WebView(context) {
    init {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        addJavascriptInterface(Bridge(), "NotesBridge")
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url.toString()
                if (url.startsWith(ORIGIN)) {
                    val path = url.removePrefix(ORIGIN).substringBefore('?')
                    if (path.startsWith("notebook/images/")) {
                        val file = picture(path.substringAfterLast('/'))
                        if (file != null) {
                            val head = file.inputStream().use { s -> ByteArray(12).also { s.read(it) } }
                            val type = when { head[0] == 0x89.toByte() -> "image/png"; head[0] == 'G'.code.toByte() -> "image/gif"; head[0] == 'R'.code.toByte() -> "image/webp"; else -> "image/jpeg" }
                            return WebResourceResponse(type, null, file.inputStream())
                        }
                    } else if (path.matches(Regex("editor/[a-zA-Z0-9._-]+"))) {
                        val type = when (path.substringAfterLast('.')) { "html" -> "text/html"; "js" -> "text/javascript"; "css" -> "text/css"; else -> "text/plain" }
                        runCatching { context.assets.open(path) }.getOrNull()?.let { return WebResourceResponse(type, "utf-8", it) }
                    }
                }
                return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }
            // The page never goes anywhere; links are handed to the app by the page itself.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        }
        loadUrl(ORIGIN + "editor/index.html")
    }

    fun call(script: String) = evaluateJavascript("window.CurodavMobile && CurodavMobile.$script", null)
    fun command(name: String, argument: String? = null) = call("command(${quoted(name)}${argument?.let { ", " + quoted(it) }.orEmpty()})")

    private inner class Bridge {
        @JavascriptInterface fun ready() { post { events.ready() } }
        @JavascriptInterface fun changed(blocks: String) { val parsed = runCatching { Json.parseToJsonElement(blocks).jsonArray }.getOrNull() ?: return; post { events.changed(parsed) } }
        @JavascriptInterface fun state(json: String) {
            val o = runCatching { Json.parseToJsonElement(json).jsonObject }.getOrNull() ?: return
            post { events.state(EditorState(o.flag("bold"), o.flag("italic"), o.flag("underline"), o.text("link"), o.flag("list"), o.flag("table"), o.flag("undo"), o.flag("redo"), o.flag("focused"), o.text("selection"))) }
        }
        @JavascriptInterface fun tapped(what: String, data: String) { val o = runCatching { Json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return; post { events.asked(what, o) } }
        @JavascriptInterface fun pick(what: String) { post { events.asked("pick", JsonObject(mapOf("what" to JsonPrimitive(what)))) } }
    }
}
