package org.curodav.feeds.data

/** The readable part of a web page as paragraphs, for the full-article view. Nothing of the page is kept on the phone. */
object Readable {
    private val drop = Regex("(?is)<(script|style|nav|header|footer|aside|form|noscript|svg|iframe)\\b.*?</\\1>")
    private val comments = Regex("(?s)<!--.*?-->")
    private val article = Regex("(?is)<article\\b[^>]*>(.*?)</article>")
    private val main = Regex("(?is)<main\\b[^>]*>(.*?)</main>")
    private val block = Regex("(?is)<(p|h[1-4]|li|blockquote)\\b[^>]*>(.*?)</\\1>")
    private val tag = Regex("(?s)<[^>]+>")
    private val space = Regex("\\s+")

    fun decode(text: String): String = text.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'").replace("&hellip;", "…").replace("&mdash;", "—").replace("&ndash;", "–")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }

    /** The title of the page, then its paragraphs; paragraphs of fewer than 40 characters are kept only when they are headings. */
    fun extract(html: String): List<String> {
        val cleaned = comments.replace(drop.replace(html, ""), "")
        val body = article.find(cleaned)?.groupValues?.get(1) ?: main.find(cleaned)?.groupValues?.get(1) ?: cleaned
        return block.findAll(body).mapNotNull { m ->
            val text = space.replace(decode(tag.replace(m.groupValues[2], " ")), " ").trim()
            val heading = m.groupValues[1].lowercase().startsWith("h")
            text.takeIf { it.isNotEmpty() && (heading || it.length >= 40) }
        }.toList()
    }
}
