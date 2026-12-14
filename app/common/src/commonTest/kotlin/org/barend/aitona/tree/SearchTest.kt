package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchTest {
    private val genealogy = Genealogy(sampleTree)

    @Test
    fun byWordsOfTheName() {
        assertEquals(listOf(3, 1), search(genealogy, "williams"))   // Joe before Robert
        assertEquals(listOf(1), search(genealogy, "  eugene  WILL "))
        assertEquals(emptyList(), search(genealogy, "eugene mary"))
        assertEquals(emptyList(), search(genealogy, " "))
    }

    @Test
    fun anUnderscoreIsASpace() {
        val tree = Genealogy(TreeResponse(listOf(TreeIndividual(1, "Mary_Ann van_Beethoven", "van_Beethoven")), emptyList()))
        assertEquals(listOf(1), search(tree, "mary ann"))
        assertEquals(listOf(1), search(tree, "Mary_Ann"))
        assertEquals(listOf(1), search(tree, "van beethoven"))
    }

    @Test
    fun aNumberIsAnIdOrAYear() {
        assertEquals(listOf(2), search(genealogy, "2"))
        assertEquals(listOf(1), search(genealogy, "1905"))   // died
        assertEquals(listOf(3), search(genealogy, "1861"))   // born
    }
}
