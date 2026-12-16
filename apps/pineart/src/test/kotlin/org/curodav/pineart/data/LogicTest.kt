package org.curodav.pineart.data

import org.curodav.sdk.ArtCollection
import org.curodav.sdk.ArtLink
import org.curodav.sdk.GraphRule
import org.curodav.sdk.Keyword
import org.curodav.sdk.Picture
import org.junit.Assert.assertEquals
import org.junit.Test

class LogicTest {
    private fun picture(uid: String, vararg tags: String, color: String = "#202020", w: Int = 100, h: Int = 100) = Picture(uid, uid, tags = tags.toList(), color = color, width = w, height = h)

    private val keywords = listOf(Keyword("Anime", category = "Category"), Keyword("Haikyu", category = "Show"), Keyword("Hinata", category = "Character"), Keyword("Spicy", sensitive = true))
    private val pictures = listOf(picture("a", "Anime", "Haikyu", "Hinata", color = "#e03030", h = 200), picture("b", "Haikyu", "Spicy", color = "#3050e0", w = 200), picture("c"))
    private val art = ArtCollection(pictures, keywords = keywords)

    private fun uids(search: Search, nsfw: Boolean = false) = Logic.find(art, nsfw, search.copy(sort = Sort.Title)).map { it.uid }

    @Test fun nsfwModeHidesOrShowsOnlyAndNamingTheKeywordDoesNotLiftIt() {
        assertEquals(listOf("a", "c"), uids(Search()))
        assertEquals(listOf("b"), uids(Search(), nsfw = true))
        assertEquals(emptyList<String>(), uids(Search(keywords = setOf("Spicy"))))
        assertEquals(emptyList<String>(), uids(Search(text = "spicy")))
        assertEquals(listOf("b"), uids(Search(keywords = setOf("Spicy")), nsfw = true))
        assertEquals(listOf("a"), uids(Search(text = "haikyu")))
    }

    @Test fun shapeColourAndKeywordsNarrow() {
        assertEquals(listOf("a"), uids(Search(shape = Shape.Tall)))
        assertEquals(listOf("a"), uids(Search(hue = Hue.Red)))
        assertEquals(Hue.Blue, Logic.hue("#3050e0"))
        assertEquals(Hue.Dark, Logic.hue("#101010"))
        assertEquals(null, Logic.hue("nope"))
        assertEquals(uids(Search()).toSet(), Logic.find(art, false, Search(seed = 4)).map { it.uid }.toSet())
        assertEquals(listOf("b", "c"), Logic.related(pictures, pictures[0]).map { it.uid })
    }

    @Test fun aRuleDropsTheEdgeACloserOneExplains() {
        val full = Logic.graph(art, listOf(pictures[0]))
        assertEquals(3, full.edges.size)
        val ruled = Logic.graph(art.copy(rules = listOf(GraphRule("r", from_category = "Category", to_category = "Character", via_category = "Show"))), listOf(pictures[0]))
        val names = ruled.edges.map { setOf(ruled.nodes[it.a].name, ruled.nodes[it.b].name) }.toSet()
        assertEquals(setOf(setOf("Anime", "Haikyu"), setOf("Haikyu", "Hinata")), names)
        assertEquals(3, Logic.tree(ruled).places.distinct().size)
    }

    @Test fun theTreeHangsKeywordsUnderBroaderOnesWithoutOverlap() {
        val many = (1..9).map { picture("p$it", "Anime", "Haikyu", "c$it") } + picture("q", "Anime") + picture("r", "Alone")
        val graph = Logic.graph(art.copy(items = many), many)
        val tree = Logic.tree(graph)
        fun at(name: String) = graph.nodes.indexOfFirst { it.name == name }
        assertEquals(-1, tree.parents[at("Anime")])
        assertEquals(at("Anime"), tree.parents[at("Haikyu")])
        assertEquals(at("Haikyu"), tree.parents[at("c1")])
        assertEquals(-1, tree.parents[at("Alone")])
        assertEquals(graph.nodes.size, tree.places.distinct().size)
        // Nine leaves stack in four columns, each branching off a trunk half a slot to one side.
        val leaf = at("c1")
        assertEquals(Logic.SLOT / 2, kotlin.math.abs(tree.trunks[leaf]!! - tree.places[leaf].first))
        assertEquals(null, tree.trunks[at("Haikyu")])
        assertEquals(Logic.LEVEL, tree.places[at("Haikyu")].second - tree.places[at("Anime")].second)
        tree.places.forEachIndexed { i, a -> tree.places.drop(i + 1).forEach { b ->
            assertEquals(true, kotlin.math.abs(a.first - b.first) >= Logic.SLOT - 1 || kotlin.math.abs(a.second - b.second) >= Logic.ROW - 1)
        } }
    }

    @Test fun theRarestKeywordLeads() {
        assertEquals(listOf("Anime", "Hinata", "Haikyu"), Logic.rarestFirst(listOf("Haikyu", "Hinata", "Anime"), pictures))
    }

    @Test fun nsfwLinkGroupsBelongToTheMode() {
        val links = listOf(ArtLink("1", group_name = "Shops"), ArtLink("2", group_name = "Art (NSFW)"))
        assertEquals(listOf("Shops"), Logic.links(links, false).map { it.first })
        assertEquals(listOf("Art (NSFW)"), Logic.links(links, true).map { it.first })
    }

    @Test fun thePhoneKeepsNoSensitivePictureOrNsfwLink() {
        val links = listOf(ArtLink("1", group_name = "Shops"), ArtLink("2", group_name = "Art NSFW"))
        val kept = Logic.keepable(art.copy(boards = listOf(org.curodav.sdk.Board("x", "Mixed", items = listOf("a", "b"))), links = links))
        assertEquals(listOf("a", "c"), kept.items.map { it.uid })
        assertEquals(listOf("a"), kept.boards.single().items)
        assertEquals(listOf("1"), kept.links.map { it.uid })
    }
}
