package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals

class NodeTextTest {
    private val robert = sampleTree.individuals[0]
    private val joe = sampleTree.individuals[2]

    @Test
    fun formatters() {
        assertEquals("Robert Eugene Williams", nodeText(robert, NodeText.NAME))
        assertEquals("Robert Eugene Williams (1822–1905)", nodeText(robert, NodeText.LIFETIME))
        assertEquals("Joe Williams (1861–)", nodeText(joe, NodeText.LIFETIME))
        assertEquals("Robert Eugene Williams (83)", nodeText(robert, NodeText.AGE))
        assertEquals("Joe Williams", nodeText(joe, NodeText.AGE))
        assertEquals("Robert Eugene Williams, * 2 Oct 1822, Weston", nodeText(robert, NodeText.BIRTH))
        assertEquals("Joe Williams", nodeText(joe, NodeText.DEATH))
        assertEquals("Robert Eugene Williams [1]", nodeText(robert, NodeText.ID))
        assertEquals("Robert Eugene Williams (12)", nodeText(robert, NodeText.DESCENDANTS, 12))
        assertEquals("Joe Williams", nodeText(joe, NodeText.DESCENDANTS))
        assertEquals("? [9]", nodeText(TreeIndividual(9), NodeText.ID))
        assertEquals("Mary Ann van Beethoven", nodeText(TreeIndividual(9, name = "Mary_Ann van_Beethoven"), NodeText.NAME))
    }
}
