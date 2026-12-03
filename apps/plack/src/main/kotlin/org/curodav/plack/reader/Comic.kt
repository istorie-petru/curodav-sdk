package org.curodav.plack.reader

import java.io.File
import java.text.Collator
import java.util.zip.ZipFile

/** A CBZ comic. Pages are the pictures in the archive, ordered by name with numbers counted as numbers, as on the web. */
class Comic(file: File) : AutoCloseable {
    private val zip = ZipFile(file)
    val pages: List<String> = zip.entries().asSequence().map { it.name }.filter { name -> EXTENSIONS.any { name.endsWith(it, ignoreCase = true) } }.toList().sortedWith(::natural)

    init { require(pages.isNotEmpty()) { "No pictures in this comic" } }

    fun read(page: Int): ByteArray = zip.getEntry(pages[page]).let { e ->
        require(e.size <= 40L * 1024 * 1024) { "A page is too large" }
        zip.getInputStream(e).use { it.readBytes() }
    }

    override fun close() = zip.close()

    companion object {
        private val EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp", ".avif")
        private val collator = Collator.getInstance()

        fun natural(a: String, b: String): Int {
            val chunk = Regex("\\d+|\\D+")
            val x = chunk.findAll(a).map { it.value }.toList()
            val y = chunk.findAll(b).map { it.value }.toList()
            for (i in 0 until minOf(x.size, y.size)) {
                val c = if (x[i][0].isDigit() && y[i][0].isDigit()) x[i].toBigInteger().compareTo(y[i].toBigInteger()) else collator.compare(x[i], y[i])
                if (c != 0) return c
            }
            return x.size - y.size
        }
    }
}

/** The place of a page in a comic or PDF, as the web reader writes it. */
object PageCfi {
    fun write(page: Int) = "epubcfi(/6/${(page + 1) * 2})"
    fun page(cfi: String): Int? = Cfi.parse(cfi)?.spineIndex
}
