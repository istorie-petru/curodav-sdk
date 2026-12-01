package org.curodav.plack

import org.curodav.sdk.Citation

/** What goes on the clipboard: plain text, and the same with italics for editors that take them. */
data class Copied(val text: String, val html: String)

/**
 * A footnote with its locator, from the templates the server formatted. A page wins over a chapter; with neither, the note
 * has no locator. A locator is only ever what the reader sees and can correct, never a guess made here.
 */
object Citing {
    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    fun chapterLocator(prefix: String, chapter: String): String {
        val name = chapter.trim().replace(Regex("\\s+"), " ")
        // A title that already says it is a chapter is not given the word twice.
        val rest = name.replace(Regex("^(chapter|chap\\.|capitolul|cap\\.)\\s*", RegexOption.IGNORE_CASE), "")
        return when {
            rest != name -> "$prefix $rest"
            name.matches(Regex("[0-9IVXLC]+")) -> "$prefix $name"
            else -> "$prefix “$name”"
        }
    }

    fun note(c: Citation, quote: String = "", page: String = "", chapter: String = ""): Copied {
        val p = page.trim()
        val (plain, rich) = when {
            p.isNotEmpty() -> c.page_template.replace("{page}", p) to c.page_template_html.replace("{page}", escape(p))
            chapter.isNotBlank() -> chapterLocator(c.chapter_prefix, chapter).let { l -> c.chapter_template.replace("{locator}", l) to c.chapter_template_html.replace("{locator}", escape(l)) }
            else -> c.footnote to c.footnote_html
        }
        val words = quote.trim().replace(Regex("\\s+"), " ")
        return if (words.isEmpty()) Copied(plain, rich) else Copied("“$words” $plain", "“${escape(words)}” $rich")
    }
}
