package org.curodav.sdk

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast

/** The token of one app in a `curodav://pair-all` link, which carries a token per app: `url=…&files=cdv_…&notes=cdv_…`. */
fun pairingConnection(link: String, app: String): Connection? {
    val text = link.trim()
    if (!text.startsWith("curodav://pair-all?")) return pairingConnection(text)
    val values = links(text)
    return connection(values["url"].orEmpty(), values[app].orEmpty())
}

/** Every app's token in a `curodav://pair-all` link; empty for anything else. */
fun pairingTokens(link: String): Map<String, String> {
    val text = link.trim()
    if (!text.startsWith("curodav://pair-all?")) return emptyMap()
    return links(text).filterKeys { it != "url" }.filterValues { it.startsWith("cdv_") }
}

/** What a pairing link from outside the app may do: a web page or another app can send one, so it never connects by itself. */
sealed interface PairingLink {
    data class Ask(val server: String) : PairingLink
    data object Refuse : PairingLink
}

/** Null when the link is not a pairing link for [app]. A connected app refuses every link. */
fun pairingLink(now: Connection?, link: String, app: String): PairingLink? {
    val next = pairingConnection(link, app) ?: return null
    return if (now != null) PairingLink.Refuse else PairingLink.Ask(next.baseUrl)
}

private fun links(text: String): Map<String, String> = text.substringAfter('?').split('&').mapNotNull { part ->
    val value = runCatching { java.net.URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrNull() ?: return@mapNotNull null
    part.substringBefore('=') to value
}.toMap()

private fun connection(url: String, token: String) =
    if ((url.startsWith("https://") || url.startsWith("http://")) && token.startsWith("cdv_")) Connection(url, token) else null

/**
 * One scan for every Curodav app: the app that read the link keeps its own token and hands each other installed
 * Curodav app its own, never another's. A token goes only to an app signed with the same key as this one, and the
 * receiving side accepts it only from such an app (the signature permission).
 */
object Pairing {
    const val ACTION = "org.curodav.action.PAIR"
    const val PERMISSION = "org.curodav.permission.PAIR"
    private const val PREFIX = "org.curodav."

    fun appKey(context: Context) = context.packageName.removePrefix(PREFIX)

    /** A link opened from outside: shows the server and connects only on a yes. Scanning a code inside the app uses [read]. */
    fun open(activity: Activity, link: String, connect: (Connection) -> Unit) {
        // Taken out of the intent, so a recreated screen does not ask a second time.
        activity.intent?.data = null
        when (val answer = pairingLink(ConnectionStore(activity).load(), link, appKey(activity))) {
            null -> Unit
            PairingLink.Refuse -> Toast.makeText(activity, "Sign out before connecting to another server", Toast.LENGTH_LONG).show()
            is PairingLink.Ask -> AlertDialog.Builder(activity)
                .setTitle("Connect to this server?")
                .setMessage("${answer.server}\n\nA link asks to connect this app. Continue only if it came from your own Curodav.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Connect") { _, _ -> read(activity, link)?.let(connect) }
                .show()
        }
    }

    /** This app's connection from a pairing link; with a link for every app, the other apps get theirs too. */
    fun read(context: Context, link: String): Connection? {
        val own = pairingConnection(link, appKey(context)) ?: return null
        handOff(context, link)
        return own
    }

    /** How many other Curodav apps on the phone were given their token. */
    fun handOff(context: Context, link: String): Int {
        val url = links(link.trim())["url"].orEmpty()
        val manager = context.packageManager
        var given = 0
        pairingTokens(link).filterKeys { it != appKey(context) }.forEach { (key, token) ->
            val target = PREFIX + key
            val ours = runCatching { manager.checkSignatures(context.packageName, target) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false)
            if (!ours || connection(url, token) == null) return@forEach
            context.sendBroadcast(Intent(ACTION).setClassName(target, PairReceiver::class.java.name).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                .putExtra("url", url).putExtra("token", token), PERMISSION)
            given++
        }
        return given
    }
}

/** Takes the token another Curodav app passed on, unless this app is already connected to a different server. */
class PairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Pairing.ACTION) return
        val url = intent.getStringExtra("url").orEmpty()
        val token = intent.getStringExtra("token").orEmpty()
        if (!(url.startsWith("https://") || url.startsWith("http://")) || !token.startsWith("cdv_")) return
        val store = ConnectionStore(context)
        val now = store.load()
        if (now == null || now.baseUrl.trimEnd('/') == url.trimEnd('/')) store.save(Connection(url, token))
    }
}
