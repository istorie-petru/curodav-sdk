package org.curodav.pineart.data

import org.curodav.sdk.ArtCollection
import org.curodav.sdk.ArtLink
import org.curodav.sdk.Keyword
import org.curodav.sdk.Picture

enum class Sort(val label: String) { Random("Random"), Newest("Newest"), Oldest("Oldest"), Title("Title") }

enum class Shape(val label: String) { Any("Any shape"), Tall("Tall"), Wide("Wide"), Square("Square") }

enum class Hue(val label: String) { Any("Any colour"), Red("Red"), Orange("Orange"), Yellow("Yellow"), Green("Green"), Blue("Blue"), Purple("Purple"), Pink("Pink"), Dark("Dark"), Light("Light"), Grey("Grey") }

data class Search(val text: String = "", val keywords: Set<String> = emptySet(), val shape: Shape = Shape.Any, val hue: Hue = Hue.Any, val sort: Sort = Sort.Random, val seed: Int = 0) {
    val narrows get() = text.isNotBlank() || keywords.isNotEmpty() || shape != Shape.Any || hue != Hue.Any
}

/** The rules of the collection, ported from Pineart and free of Android, so they are easily tested. */
object Logic {
    /** The family a colour belongs to, from the picture's dominant colour (#rrggbb). */
    fun hue(colour: String): Hue? {
        val value = colour.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16) ?: return null
        val r = (value shr 16) / 255f; val g = (value shr 8 and 255) / 255f; val b = (value and 255) / 255f
        val max = maxOf(r, g, b); val min = minOf(r, g, b); val light = (max + min) / 2; val spread = max - min
        if (light < 0.16f) return Hue.Dark
        if (light > 0.86f) return Hue.Light
        if (spread < 0.09f) return Hue.Grey
        val degrees = (60 * when (max) { r -> ((g - b) / spread).mod(6f); g -> (b - r) / spread + 2; else -> (r - g) / spread + 4 })
        return when { degrees < 15 || degrees >= 345 -> Hue.Red; degrees < 45 -> Hue.Orange; degrees < 70 -> Hue.Yellow; degrees < 165 -> Hue.Green
            degrees < 255 -> Hue.Blue; degrees < 295 -> Hue.Purple; else -> Hue.Pink }
    }

    private fun shapeOf(p: Picture): Shape {
        val ratio = p.width.toFloat() / p.height.coerceAtLeast(1)
        return when { ratio < 0.92f -> Shape.Tall; ratio > 1.08f -> Shape.Wide; else -> Shape.Square }
    }

    private fun sensitive(keywords: List<Keyword>) = keywords.filter { it.sensitive }.map { it.name.lowercase() }.toSet()

    /**
     * Pineart's NSFW mode: off leaves sensitive pictures out, on shows only them. Strict: naming a sensitive keyword in a search
     * does not lift the rule (István 2026-12-16).
     */
    fun visible(pictures: List<Picture>, keywords: List<Keyword>, nsfw: Boolean, @Suppress("UNUSED_PARAMETER") search: Search = Search()): List<Picture> {
        val hidden = sensitive(keywords)
        if (hidden.isEmpty()) return if (nsfw) emptyList() else pictures
        return pictures.filter { p -> p.tags.any { it.lowercase() in hidden } == nsfw }
    }

    /** What the phone may keep on its storage: never a sensitive picture or an NSFW link, whatever the mode. */
    fun keepable(art: ArtCollection): ArtCollection {
        val items = visible(art.items, art.keywords, false)
        val uids = items.mapTo(HashSet()) { it.uid }
        return art.copy(items = items, boards = art.boards.map { b -> b.copy(items = b.items.filter { it in uids }) }, links = art.links.filter { !it.group_name.contains("nsfw", true) })
    }

    fun find(art: ArtCollection, nsfw: Boolean, search: Search, among: List<Picture> = art.items): List<Picture> {
        val words = search.text.lowercase().split(' ').filter { it.isNotBlank() }
        val boards = art.boards.filter { !it.automatic }
        val found = visible(among, art.keywords, nsfw, search).filter { p ->
            search.keywords.all { k -> p.tags.any { it.equals(k, true) } } &&
                (search.shape == Shape.Any || shapeOf(p) == search.shape) && (search.hue == Hue.Any || hue(p.color) == search.hue) &&
                (words.isEmpty() || (p.title + " " + p.description + " " + p.tags.joinToString(" ") + " " + boards.filter { p.uid in it.items }.joinToString(" ") { it.name })
                    .lowercase().let { text -> words.all { it in text } })
        }
        return when (search.sort) {
            // The same seed keeps the same shuffle, so the wall does not jump while it is looked at.
            Sort.Random -> found.sortedBy { (it.uid.hashCode() * 31 + search.seed * 0x9E3779B9.toInt()).let { h -> (h xor (h ushr 15)) * 0x2C1B3C6D } }
            Sort.Newest -> found.sortedByDescending { it.added_at }
            Sort.Oldest -> found.sortedBy { it.added_at }
            Sort.Title -> found.sortedBy { it.title.lowercase() }
        }
    }

    /** Pictures sharing the most keywords, topped up with the closest in colour. */
    fun related(pictures: List<Picture>, of: Picture, most: Int = 24): List<Picture> {
        val mine = of.tags.map { it.lowercase() }.toSet()
        fun rgb(c: String) = c.removePrefix("#").toIntOrNull(16)
        fun far(c: String): Int {
            val a = rgb(of.color) ?: return Int.MAX_VALUE; val b = rgb(c) ?: return Int.MAX_VALUE
            return listOf(16, 8, 0).sumOf { s -> ((a shr s and 255) - (b shr s and 255)).let { it * it } }
        }
        return pictures.filter { it.uid != of.uid }.sortedWith(compareByDescending<Picture> { p -> p.tags.count { it.lowercase() in mine } }.thenBy { far(it.color) }).take(most)
    }

    /** A picture's keywords, the one on the fewest pictures first, so what is particular to it leads. */
    fun rarestFirst(keywords: List<String>, pictures: List<Picture>): List<String> {
        val counts = HashMap<String, Int>()
        pictures.forEach { p -> p.tags.forEach { counts.merge(it.lowercase(), 1, Int::plus) } }
        return keywords.sortedWith(compareBy<String> { counts[it.lowercase()] ?: 0 }.thenBy { it.lowercase() })
    }

    /** Links in a group whose name says NSFW belong to NSFW mode. */
    fun links(links: List<ArtLink>, nsfw: Boolean): List<Pair<String, List<ArtLink>>> =
        links.filter { it.group_name.contains("nsfw", true) == nsfw }.groupBy { it.group_name.trim() }.toList()

    // ---- the graph ----

    data class Node(val name: String, val category: String, val count: Int)
    data class Edge(val a: Int, val b: Int, val weight: Int)
    data class Graph(val nodes: List<Node>, val edges: List<Edge>)

    /** Keywords joined when pictures carry both; rules then drop the edges a closer one already explains. */
    fun graph(art: ArtCollection, pictures: List<Picture>): Graph {
        val category = art.keywords.associate { it.name.lowercase() to it.category }
        val counts = LinkedHashMap<String, Int>()
        val names = HashMap<String, String>()
        pictures.forEach { p -> p.tags.forEach { t -> names.putIfAbsent(t.lowercase(), t); counts.merge(t.lowercase(), 1, Int::plus) } }
        val keys = counts.keys.sortedByDescending { counts.getValue(it) }
        val index = keys.withIndex().associate { it.value to it.index }
        val weights = HashMap<Pair<Int, Int>, Int>()
        pictures.forEach { p ->
            val mine = p.tags.mapNotNull { index[it.lowercase()] }.distinct().sorted()
            for (i in mine.indices) for (j in i + 1 until mine.size) weights.merge(mine[i] to mine[j], 1, Int::plus)
        }
        val nodes = keys.map { Node(names.getValue(it), category[it].orEmpty(), counts.getValue(it)) }
        fun of(i: Int) = nodes[i].category.lowercase()
        // The whole neighbourhood is read before anything is dropped, so the order of the edges does not matter.
        val near = HashMap<Int, MutableSet<String>>()
        weights.keys.forEach { (a, b) -> near.getOrPut(a) { mutableSetOf() }.add(of(b)); near.getOrPut(b) { mutableSetOf() }.add(of(a)) }
        val edges = weights.entries.filter { (pair, _) ->
            val (a, b) = pair
            art.rules.none { r -> listOf(a to b, b to a).any { (to, from) ->
                of(from) == r.from_category.lowercase() && of(to) == r.to_category.lowercase() && of(from).isNotEmpty() && of(to).isNotEmpty() && r.via_category.lowercase() in near[to].orEmpty()
            } }
        }.map { Edge(it.key.first, it.key.second, it.value) }.sortedWith(compareBy({ it.a }, { it.b }))
        return Graph(nodes, edges)
    }

    /** The room a keyword takes, the drop to the next level, and between the rows of a block of leaves (in dp). */
    const val SLOT = 104f
    const val LEVEL = 132f
    const val ROW = 96f

    /** `trunks` holds, for a leaf in a stacked block, where the line it branches off runs down (between two columns). */
    data class Tree(val places: List<Pair<Float, Float>>, val parents: List<Int>, val trunks: List<Float?>)

    /**
     * Draws the graph as a tree. A keyword hangs from the one it shares most pictures with among those on more pictures
     * than itself (the closest in number when equal), so the broad ones are at the top. Leaves under one parent are
     * stacked in a block to keep the tree narrow; keywords sharing nothing gather in a block at the end.
     */
    fun tree(graph: Graph): Tree {
        val n = graph.nodes.size
        val parents = MutableList(n) { -1 }
        val best = IntArray(n)
        // Nodes come most used first, so a smaller index is a broader keyword and no loop can form.
        graph.edges.forEach { e ->
            val up = minOf(e.a, e.b); val down = maxOf(e.a, e.b)
            if (e.weight > best[down] || e.weight == best[down] && up > parents[down]) { best[down] = e.weight; parents[down] = up }
        }
        val children = Array(n) { mutableListOf<Int>() }
        parents.forEachIndexed { i, p -> if (p >= 0) children[p].add(i) }
        val size = IntArray(n)
        for (i in n - 1 downTo 0) size[i] = 1 + children[i].sumOf { size[it] }
        val x = FloatArray(n); val y = FloatArray(n)
        val trunks = arrayOfNulls<Float>(n)

        /** Lays the given nodes from `left` at height `top`; answers the width used. */
        fun lay(nodes: List<Int>, left: Float, top: Float, place: (Int, Float, Float) -> Float): Float {
            val (leaves, branches) = nodes.partition { children[it].isEmpty() }
            var used = 0f
            branches.sortedByDescending { size[it] }.forEach { used += place(it, left + used, top) }
            if (leaves.isNotEmpty()) {
                val columns = if (leaves.size <= 3) leaves.size else if (leaves.size <= 8) 2 else 4
                leaves.forEachIndexed { at, i ->
                    x[i] = left + used + (at % columns + 0.5f) * SLOT; y[i] = top + at / columns * ROW
                    if (leaves.size > columns) trunks[i] = left + used + (at % columns / 2 * 2 + 1) * SLOT
                }
                used += columns * SLOT
            }
            return used
        }

        fun place(i: Int, left: Float, top: Float): Float {
            val width = maxOf(SLOT, lay(children[i], left, top + LEVEL, ::place))
            x[i] = left + width / 2; y[i] = top
            return width
        }

        lay(parents.indices.filter { parents[it] < 0 }, 0f, 0f, ::place)
        return Tree(List(n) { x[it] to y[it] }, parents, trunks.toList())
    }
}
