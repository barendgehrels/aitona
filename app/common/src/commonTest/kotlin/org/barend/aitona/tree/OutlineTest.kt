package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OutlineTest {
    private val genealogy = Genealogy(sampleTree)

    private fun keys(mode: TreeMode, expanded: Set<String>) =
        outlineRows(genealogy, mode, expanded, NodeText.NAME).map { it.key }

    @Test
    fun collapsedShowsRootsAndSpouses() {
        val rows = outlineRows(genealogy, TreeMode.Descendants, emptySet(), NodeText.NAME)
        assertEquals(listOf("d/1", "s"), rows.map { it.key })
        assertTrue(rows[0].expandable)
        assertFalse(rows[0].expanded)
        assertEquals("1", rows[1].text)   // the screen adds "Spouses"
        assertNull(rows[1].individualId)
    }

    @Test
    fun expandedShowsChildren() {
        assertEquals(listOf("d/1", "d/1/3", "s"), keys(TreeMode.Descendants, setOf("d/1")))
        assertEquals(listOf("d/1", "s", "s/2", "s/2/3"), keys(TreeMode.Descendants, setOf("s", "s/2")))
        val joe = outlineRows(genealogy, TreeMode.Descendants, setOf("d/1"), NodeText.NAME)[1]
        assertEquals(1, joe.depth)
        assertFalse(joe.expandable)
    }

    @Test
    fun pedigreeShowsParents() {
        assertEquals(listOf("p/3", "p/3/1", "p/3/2"), keys(TreeMode.Pedigree(3), setOf("p/3")))
    }

    @Test
    fun noOneBelowThemselves() {
        // Wrong data: Robert is his own child
        val wrong = sampleTree.copy(families = sampleTree.families + TreeFamily(3, husband = 1, children = listOf(TreeChild(1))))
        val rows = outlineRows(Genealogy(wrong), TreeMode.Pedigree(1), setOf("p/1", "p/1/1"), NodeText.NAME)
        assertEquals(listOf("p/1"), rows.map { it.key })
    }

    @Test
    fun parentKeys() {
        assertEquals("d/1/3", parentKey("d/1/3/7"))
        assertNull(parentKey("d/1"))
        assertEquals("s", parentKey("s/2"))
        assertNull(parentKey("s"))
    }

    @Test
    fun theLeftOutAreInAGroupOfTheirOwn() {
        // Two unlinked individuals, one of them left out of the tree; Mary (a spouse) too. By surname
        val tree = sampleTree.copy(
            individuals = sampleTree.individuals.map { if (it.id == 2) it.copy(useIn = "-tree") else it } +
                TreeIndividual(8, "Peter Fisher", "Fisher", "M", useIn = "-tree, -family") +
                TreeIndividual(9, "Ken Fisher", "Fisher", "M"),
        )
        val genealogy = Genealogy(tree)
        val rows = outlineRows(genealogy, TreeMode.Descendants, setOf("x"), NodeText.NAME)
        assertEquals(listOf("d/1", "d/9", "x", "x/8", "x/2"), rows.map { it.key })
        assertTrue(rows[2].isLeftOutGroup)
        assertEquals("2", rows[2].text)
        assertEquals("x", parentKey("x/8"))
        assertEquals("x/8", keyOf(genealogy, TreeMode.Descendants, 8))
        // Still below their partner
        assertEquals("d/1", keyOf(genealogy, TreeMode.Descendants, 1))
    }

    @Test
    fun keyOfFindsTheShortestPath() {
        assertEquals("d/1", keyOf(genealogy, TreeMode.Descendants, 1))
        assertEquals("d/1/3", keyOf(genealogy, TreeMode.Descendants, 3))
        assertEquals("s/2", keyOf(genealogy, TreeMode.Descendants, 2))
        assertEquals("p/3/2", keyOf(genealogy, TreeMode.Pedigree(3), 2))
        assertNull(keyOf(genealogy, TreeMode.Pedigree(1), 3))
        assertNull(keyOf(genealogy, TreeMode.Descendants, 99))
        assertEquals(listOf("d/1", "d/1/3"), keysAbove("d/1/3/7"))
        assertEquals(listOf("s", "s/2"), keysAbove("s/2/3"))
    }

    @Test
    fun aRevealedKeyIsVisibleWhenTheKeysAboveAreExpanded() {
        for (mode in listOf(TreeMode.Descendants, TreeMode.Pedigree(3))) {
            for (id in 1..3) {
                val key = keyOf(genealogy, mode, id) ?: continue
                assertTrue(key in keys(mode, keysAbove(key).toSet()), "$key in $mode")
            }
        }
    }
}
