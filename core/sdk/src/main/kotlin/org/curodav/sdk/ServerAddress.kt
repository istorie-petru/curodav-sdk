package org.curodav.sdk

import java.net.URI

/**
 * Plain http:// is allowed only to a server at home: a private LAN address, a Tailscale address or name, or a name that
 * only exists on the local network. Anything else must use https://, so a token never crosses the internet in clear.
 * Tailscale traffic is encrypted by Tailscale itself. Names are judged as typed, never looked up.
 */
fun plainHttpAllowed(host: String): Boolean {
    val name = host.trim().trim('[', ']').trimEnd('.').lowercase()
    if (name.isEmpty()) return false
    ipv4(name)?.let { (a, b) ->
        return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254) ||
            (a == 100 && b in 64..127) // Tailscale and other carrier-grade NAT addresses
    }
    if (':' in name) return name == "::1" || name.startsWith("fc") || name.startsWith("fd") || name.startsWith("fe8") ||
        name.startsWith("fe9") || name.startsWith("fea") || name.startsWith("feb")
    if ('.' !in name) return true // a bare machine name such as "nas" or "localhost"
    return HOME_SUFFIXES.any { name.endsWith(it) }
}

private val HOME_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal", ".localdomain", ".ts.net", ".localhost")

private fun ipv4(name: String): Pair<Int, Int>? {
    val parts = name.split('.')
    if (parts.size != 4) return null
    val numbers = parts.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 && it.isNotEmpty() && it.all(Char::isDigit) } ?: return null }
    return numbers[0] to numbers[1]
}

/** What the user typed, as an address: without a scheme it gets http:// for a server at home and https:// otherwise. */
fun serverAddress(typed: String): String {
    val text = typed.trim().trimEnd('/')
    if (text.startsWith("https://", true) || text.startsWith("http://", true)) return text
    val host = runCatching { URI("http://$text").host }.getOrNull() ?: text.substringBefore('/').substringBefore(':')
    return (if (plainHttpAllowed(host)) "http://" else "https://") + text
}

/** Why the apps will not use this address, or null when they will. */
fun addressProblem(url: String): String? {
    val uri = runCatching { URI(url.trim()) }.getOrNull()
    val scheme = uri?.scheme?.lowercase()
    val host = uri?.host
    return when {
        uri == null || host.isNullOrEmpty() || scheme !in setOf("http", "https") -> "That is not a server address"
        scheme == "http" && !plainHttpAllowed(host) ->
            "http:// works only at home: a local network address, a Tailscale address, or a .local or .ts.net name. Use https:// for $host"
        else -> null
    }
}

/** Thrown before any request to an address [addressProblem] refuses; apps show its message as it is. */
class AddressRefused(message: String) : IllegalArgumentException(message)
