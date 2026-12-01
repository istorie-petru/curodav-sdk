package org.curodav.plack.reader

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import org.w3c.dom.Document

/**
 * Kindle books: MOBI and AZW3 (KF8). The text records are unpacked (plain, PalmDOC or Huffman) and split into parts; the
 * loose HTML is read by [Html]. Protected (DRM) books are refused.
 */
class Mobi(file: File) : Book {
    private val data = RandomAccessFile(file, "r")
    private val offsets: LongArray
    private val firstImage: Int
    private val kf8: Boolean
    private val parts: List<String>
    override val sections: List<Book.Section>
    override val sharesPlaces = false

    init {
        require(data.length() > 78) { "This is not a Kindle book" }
        data.seek(76)
        val count = data.readUnsignedShort()
        offsets = LongArray(count + 1)
        for (i in 0 until count) { data.seek(78L + 8 * i); offsets[i] = data.readInt().toLong() and 0xffffffffL }
        offsets[count] = data.length()

        var base = 0
        var header = record(0)
        require(header.size > 132 && String(header, 16, 4, Charsets.US_ASCII) == "MOBI") { "This is not a Kindle book" }
        // A file made for old and new Kindles holds both; read the newer half.
        val boundary = exth(header, 121)
        if (boundary != null && boundary in 1 until count && u32(header, 36) < 8) { base = boundary; header = record(base) }

        val compression = u16(header, 0)
        require(u16(header, 12) == 0) { "This book is protected (DRM) and cannot be opened" }
        val textRecords = u16(header, 8)
        val headerLength = u32(header, 20)
        val charset = if (u32(header, 28) == 65001) Charsets.UTF_8 else charset("windows-1252")
        kf8 = u32(header, 36) >= 8
        val extra = if (headerLength >= 0xE4 && header.size >= 244) u16(header, 242) else 0
        val image = u32(header, 108)
        firstImage = if (image <= 0) -1 else image + if (image < base) base else 0
        val huffman = if (compression == HUFFMAN) Huffman((0 until u32(header, 116)).map { record(base + u32(header, 112) + it) }) else null

        val out = ByteArrayOutputStream()
        for (i in 1..textRecords) {
            val raw = trim(record(base + i), extra)
            out.write(when (compression) { 1 -> raw; 2 -> palmDoc(raw); HUFFMAN -> huffman!!.unpack(raw); else -> error("This book is packed in an unknown way") })
            require(out.size() <= MAX_TEXT) { "This book is too large" }
        }
        var text = out.toByteArray()

        if (kf8) {
            // The record "FDST" says where the pages end and the style sheets start.
            val fdst = u32(header, 192)
            val table = if (fdst > 0 && base + fdst < count) record(base + fdst) else null
            if (table != null && table.size >= 20 && String(table, 0, 4, Charsets.US_ASCII) == "FDST") text = text.copyOfRange(0, u32(table, 16).coerceIn(0, text.size))
            parts = text.toString(charset).split(Regex("(?=<\\?xml )")).filter { visible(it) }
        } else {
            parts = withAnchors(text).toString(charset).split(Regex("<\\s*mbp:pagebreak[^>]*>", RegexOption.IGNORE_CASE)).filter { visible(it) }
        }
        require(parts.isNotEmpty()) { "The book has no pages to show" }
        sections = parts.mapIndexed { i, p -> Book.Section(i, "$i", "/6/${(i + 1) * 2}", p.length.toLong()) }
    }

    private fun visible(part: String) = part.contains("<img", true) || part.replace(Regex("(?s)<head.*?</head>|<[^>]*>"), "").isNotBlank()

    /** Old Kindle links point at a byte position; mark each such position so links and contents can find it. */
    private fun withAnchors(text: ByteArray): ByteArray {
        val latin = String(text, Charsets.ISO_8859_1)
        val targets = Regex("filepos\\s*=\\s*[\"']?0*([0-9]+)").findAll(latin).mapNotNull { it.groupValues[1].toIntOrNull() }.filter { it in 1 until text.size }.toSortedSet()
        if (targets.isEmpty()) return text
        val out = ByteArrayOutputStream(text.size + targets.size * 24)
        var from = 0
        for (target in targets) {
            var at = target
            // Never inside a tag or inside one character.
            val open = latin.lastIndexOf('<', at - 1)
            if (open >= 0 && latin.indexOf('>', open) >= at) at = open
            while (at > 0 && (text[at].toInt() and 0xC0) == 0x80) at--
            if (at < from) at = from
            out.write(text, from, at - from)
            out.write("<a id=\"fp$target\"></a>".toByteArray())
            from = at
        }
        out.write(text, from, text.size - from)
        return out.toByteArray()
    }

    override fun document(section: Book.Section): Document = Html.parse(parts[section.index])

    override fun picture(from: String, attributes: (String) -> String): String? {
        attributes("recindex").toIntOrNull()?.let { return "img:$it" }
        val embed = Regex("kindle:embed:([0-9A-Va-v]+)").find(attributes("src")) ?: return null
        return embed.groupValues[1].toIntOrNull(32)?.let { "img:$it" }
    }

    override fun read(path: String): ByteArray? {
        val n = path.removePrefix("img:").toIntOrNull() ?: return null
        val at = firstImage + n - 1
        if (firstImage < 0 || n < 1 || at >= offsets.size - 1) return null
        return record(at)
    }

    override fun contents(): List<TocEntry> {
        // Old Kindle books carry a contents page whose links name byte positions.
        val where = HashMap<String, Int>()
        parts.forEachIndexed { i, p -> Regex("<a id=\"(fp[0-9]+)\"></a>").findAll(p).forEach { where[it.groupValues[1]] = i } }
        val links = Regex("(?is)<a\\b[^>]*filepos\\s*=\\s*[\"']?0*([0-9]+)[^>]*>(.*?)</a>")
        val best = parts.map { p ->
            links.findAll(p).mapNotNull { m ->
                val key = "fp${m.groupValues[1]}"
                val title = Html.decode(m.groupValues[2].replace(Regex("<[^>]*>"), "")).trim()
                where[key]?.takeIf { title.isNotEmpty() && !title.all { it.isDigit() } }?.let { TocEntry(title.take(80), it, key) }
            }.toList()
        }.maxByOrNull { it.size }.orEmpty()
        return if (best.size >= 3) best else firstLines()
    }

    @Synchronized
    private fun record(i: Int): ByteArray {
        require(i >= 0 && i < offsets.size - 1) { "The book file is damaged" }
        val size = offsets[i + 1] - offsets[i]
        require(size in 0..MAX_RECORD) { "The book file is damaged" }
        return ByteArray(size.toInt()).also { data.seek(offsets[i]); data.readFully(it) }
    }

    override fun close() = data.close()

    companion object {
        private const val HUFFMAN = 17480
        private const val MAX_RECORD = 40L * 1024 * 1024
        private const val MAX_TEXT = 60 * 1024 * 1024

        private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 255) shl 8) or (b[at + 1].toInt() and 255)
        private fun u32(b: ByteArray, at: Int) = (u16(b, at) shl 16) or u16(b, at + 2)

        private fun exth(header: ByteArray, wanted: Int): Int? {
            if (u32(header, 128) and 0x40 == 0) return null
            var at = 16 + u32(header, 20)
            if (at + 12 > header.size) return null
            val count = u32(header, at + 8)
            at += 12
            repeat(count) {
                if (at + 8 > header.size) return null
                val type = u32(header, at)
                val length = u32(header, at + 4)
                if (length < 8) return null
                if (type == wanted && length >= 12 && at + 12 <= header.size) return u32(header, at + 8)
                at += length
            }
            return null
        }

        /** Each text record may carry extra notes after the text; they are cut off. */
        private fun trim(record: ByteArray, flags: Int): ByteArray {
            var end = record.size
            var bits = flags ushr 1
            while (bits != 0) {
                if (bits and 1 != 0 && end > 0) {
                    var value = 0
                    for (i in maxOf(0, end - 4) until end) {
                        val b = record[i].toInt() and 255
                        if (b and 0x80 != 0) value = 0
                        value = (value shl 7) or (b and 0x7f)
                    }
                    end = (end - value).coerceAtLeast(0)
                }
                bits = bits ushr 1
            }
            if (flags and 1 != 0 && end > 0) end = (end - ((record[end - 1].toInt() and 3) + 1)).coerceAtLeast(0)
            return record.copyOf(end)
        }

        fun palmDoc(input: ByteArray): ByteArray {
            var out = ByteArray(8192)
            var n = 0
            fun put(b: Int) { if (n == out.size) out = out.copyOf(n * 2); out[n++] = b.toByte() }
            var i = 0
            while (i < input.size) {
                val c = input[i++].toInt() and 255
                when {
                    c in 1..8 -> repeat(c) { if (i < input.size) put(input[i++].toInt()) }
                    c < 0x80 -> put(c)
                    c >= 0xC0 -> { put(32); put(c xor 0x80) }
                    i < input.size -> {
                        val pair = (c shl 8) or (input[i++].toInt() and 255)
                        val back = (pair shr 3) and 0x7ff
                        if (back in 1..n) repeat((pair and 7) + 3) { put(out[n - back].toInt()) }
                    }
                }
            }
            return out.copyOf(n)
        }
    }

    /** The Huffman packing of some Kindle books: a code table (HUFF) and dictionaries of phrases (CDIC). */
    private class Huffman(records: List<ByteArray>) {
        private val lengths = IntArray(256)
        private val last = BooleanArray(256)
        private val first = LongArray(256)
        private val minimum = LongArray(33)
        private val maximum = LongArray(33)
        private val phrases = ArrayList<ByteArray>()
        private val unpacked = ArrayList<Boolean>()

        init {
            val huff = records.first()
            require(String(huff, 0, 4, Charsets.US_ASCII) == "HUFF") { "The book file is damaged" }
            val one = u32(huff, 8)
            val two = u32(huff, 12)
            for (i in 0 until 256) {
                val v = u32(huff, one + 4 * i).toLong() and 0xffffffffL
                lengths[i] = (v and 0x1f).toInt()
                last[i] = v and 0x80 != 0L
                require(lengths[i] in 1..32) { "The book file is damaged" }
                first[i] = (((v ushr 8) + 1) shl (32 - lengths[i])) - 1
            }
            for (length in 1..32) {
                val low = u32(huff, two + 8 * (length - 1)).toLong() and 0xffffffffL
                val high = u32(huff, two + 8 * (length - 1) + 4).toLong() and 0xffffffffL
                minimum[length] = low shl (32 - length)
                maximum[length] = ((high + 1) shl (32 - length)) - 1
            }
            for (cdic in records.drop(1)) {
                require(String(cdic, 0, 4, Charsets.US_ASCII) == "CDIC") { "The book file is damaged" }
                val total = u32(cdic, 8)
                val count = minOf(1 shl u32(cdic, 12), total - phrases.size)
                for (i in 0 until count) {
                    val at = 16 + u16(cdic, 16 + 2 * i)
                    val info = u16(cdic, at)
                    phrases.add(cdic.copyOfRange(at + 2, at + 2 + (info and 0x7fff)))
                    unpacked.add(info and 0x8000 != 0)
                }
            }
        }

        fun unpack(input: ByteArray, depth: Int = 0): ByteArray {
            require(depth < 32) { "The book file is damaged" }
            val padded = input.copyOf(input.size + 8)
            fun word(at: Int): Long { var v = 0L; for (i in 0 until 8) v = (v shl 8) or (if (at + i < padded.size) padded[at + i].toLong() and 255 else 0); return v }
            val out = ByteArrayOutputStream()
            var left = input.size * 8
            var position = 0
            var window = word(0)
            var n = 32
            while (true) {
                if (n <= 0) { position += 4; window = word(position); n += 32 }
                val code = (window ushr n) and 0xffffffffL
                val top = (code ushr 24).toInt()
                var length = lengths[top]
                var high = first[top]
                if (!last[top]) {
                    while (length < 32 && code < minimum[length]) length++
                    high = maximum[length]
                }
                n -= length
                left -= length
                if (left < 0) break
                val index = ((high - code) ushr (32 - length)).toInt()
                require(index in phrases.indices) { "The book file is damaged" }
                if (!unpacked[index]) {
                    val inner = phrases[index]
                    unpacked[index] = true
                    phrases[index] = ByteArray(0)
                    phrases[index] = unpack(inner, depth + 1)
                }
                out.write(phrases[index])
                require(out.size() < 1 shl 22) { "The book file is damaged" }
            }
            return out.toByteArray()
        }
    }
}
