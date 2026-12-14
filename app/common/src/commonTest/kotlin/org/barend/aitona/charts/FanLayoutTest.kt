package org.barend.aitona.charts

import org.barend.aitona.tree.Genealogy
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeEvent
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.tree.TreeIndividual
import org.barend.aitona.tree.TreeResponse
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FanLayoutTest {
    /** Every character half an em wide; bold a little wider */
    private val width = TextWidth { text, isBold -> text.length * if (isBold) 0.58f else 0.5f }

    private fun person(id: Int, name: String, born: Int? = null, died: Int? = null) = TreeIndividual(
        id, name, name.substringAfterLast(' '),
        birth = born?.let { TreeEvent(sortDate = "${it}0101e") },
        death = died?.let { TreeEvent(sortDate = "${it}0101e") },
    )

    /** John (1) and Mary (2) with three children; the first has a line of five more generations */
    private val genealogy: Genealogy = run {
        val individuals = mutableListOf(
            person(1, "John Johnson", 1850, 1920), person(2, "Mary Smith", 1855, 1930),
            person(3, "Peter Johnson", 1880), person(4, "Kate Johnson", 1882, 1883), person(5, "Ken Johnson"),
        )
        val families = mutableListOf(TreeFamily(100, husband = 1, wife = 2, children = listOf(TreeChild(3), TreeChild(4), TreeChild(5))))
        var parent = 3
        for (generation in 1..5) {
            val child = 10 + generation
            individuals += person(child, "Child$generation Johnson")
            families += TreeFamily(100 + generation, husband = parent, children = listOf(TreeChild(child)))
            parent = child
        }
        Genealogy(TreeResponse(individuals, families))
    }

    @Test
    fun fiveGenerationsAndTheNextAsANumber() {
        val layout = fanLayout(genealogy, 1, width)!!
        assertEquals(1, layout.rootId)
        assertEquals(4, layout.segments.maxOf { it.depth })
        val outer = layout.segments.filter { it.depth == 4 }
        assertEquals(listOf(13), outer.map { it.id })                 // Child3, the fifth generation
        assertEquals(1, outer.single().more)                          // Child4 behind +1
        assertTrue(layout.segments.none { it.id == 14 })
    }

    @Test
    fun theChildrenShareTheWholeCircle() {
        val layout = fanLayout(genealogy, 1, width)!!
        val children = layout.segments.filter { it.depth == 1 }
        assertEquals(listOf(3, 4, 5), children.map { it.id })
        assertEquals(0f, children.first().a0)
        assertTrue(abs(children.last().a1 - 360f) < 0.01f)
        for ((a, b) in children.zipWithNext()) assertEquals(a.a1, b.a0)
        // A grandchild lies within the angles of its parent
        val grandchild = layout.segments.single { it.id == 11 }
        val parent = children.first()
        assertTrue(grandchild.a0 >= parent.a0 && grandchild.a1 <= parent.a1 + 0.01f)
    }

    @Test
    fun theMiddleHasNameYearsAndPartner() {
        val layout = fanLayout(genealogy, 1, width)!!
        assertEquals(listOf("John Johnson", "1850–1920", "⚭ Mary Smith  1855–1930"), layout.center.map { it.text })
        assertTrue(centerHeight(layout.center) < 2 * CENTER_R)
    }

    @Test
    fun whatIsShownFits() {
        val layout = fanLayout(genealogy, 1, width)!!
        for (segment in layout.segments.filter { it.lines.isNotEmpty() }) {
            val length = segment.lines.maxOf { width.em(it.text, it.style.isBold) * it.size * PT }
            assertTrue(segment.textRadius - length / 2 >= segment.r0, "${segment.id} starts inside its ring")
            assertTrue(segment.textRadius + length / 2 <= segment.r1, "${segment.id} ends inside its ring")
        }
        assertEquals("Kate Johnson", layout.segments.single { it.id == 4 }.lines.first().text)
    }

    @Test
    fun aTapFindsTheSegment() {
        val layout = fanLayout(genealogy, 1, width)!!
        val peter = layout.segments.single { it.id == 3 }
        val mid = (peter.a0 + peter.a1) / 2
        assertEquals(3, layout.segmentAt((peter.r0 + peter.r1) / 2, mid)?.id)
        assertEquals(3, layout.segmentAt((peter.r0 + peter.r1) / 2, mid - 360f)?.id)
        assertNull(layout.segmentAt(FAN_RADIUS + 1f, mid))
        assertNull(fanLayout(genealogy, 999, width))
    }

    @Test
    fun shorterNames() {
        assertEquals(listOf("John Henry Johnson", "John Johnson", "John"), shortNames("John Henry Johnson", "Johnson"))
        assertEquals(listOf("Ludwig van Beethoven", "Ludwig"), shortNames("Ludwig van_Beethoven", "van_Beethoven"))
        assertEquals(listOf("John Henry van Johnson", "John van Johnson", "John"), shortNames("John Henry van Johnson", "Johnson"))
        assertEquals(listOf("Mary Ann Smith", "Mary Ann"), shortNames("Mary_Ann Smith"))
        assertEquals(listOf("?"), shortNames(""))
    }

    @Test
    fun yearsOfALife() {
        assertEquals("1850–1920", lifeYears(person(1, "A", 1850, 1920)))
        assertEquals("* 1850", lifeYears(person(1, "A", 1850)))
        assertEquals("† 1920", lifeYears(person(1, "A", died = 1920)))
        assertEquals("†", lifeYears(TreeIndividual(1, "A", death = TreeEvent(date = "unknown"))))
        assertEquals("", lifeYears(person(1, "A")))
    }

    @Test
    fun colors() {
        assertEquals(0xFFFFFFFF, mix(0xFF1B7F79, 0xFFFFFFFF, 1f))
        assertEquals(0xFF1B7F79, mix(0xFF1B7F79, 0xFFFFFFFF, 0f))
        assertEquals(0xFF1B7F79, shade(0xFF1B7F79, 0f))
        assertEquals(0xFF1B7F79, shade(0xFF1B7F79, 1f))
        assertTrue(shade(0xFF1B7F79, 0.1f) != 0xFF1B7F79)
    }
}
