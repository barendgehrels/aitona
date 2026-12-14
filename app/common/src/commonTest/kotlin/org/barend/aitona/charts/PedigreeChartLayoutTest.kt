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

class PedigreeChartLayoutTest {
    /** Every character half an em wide; bold a little wider */
    private val width = TextWidth { text, isBold -> text.length * if (isBold) 0.58f else 0.5f }

    private fun person(id: Int, name: String, born: Int? = null, died: Int? = null) = TreeIndividual(
        id, name, name.substringAfterLast(' '),
        birth = born?.let { TreeEvent(sortDate = "${it}0101e") },
        death = died?.let { TreeEvent(sortDate = "${it}0101e") },
    )

    /**
     * Peter (1), son of John (2) and Mary (3). John and George (6), Mary's father, are brothers:
     * Arthur (4) and Alice (5) are there twice. Mary's mother is unknown (7).
     */
    private val genealogy = Genealogy(
        TreeResponse(
            listOf(
                person(1, "Peter Smith", 1950), person(2, "John Smith", 1920, 1990), person(3, "Mary Smith", 1922, 2001),
                person(4, "Arthur Smith", 1890, 1960), person(5, "Alice Brown", 1892, 1970), person(6, "George Smith", 1895),
                person(7, "N.N."),
            ),
            listOf(
                TreeFamily(10, husband = 2, wife = 3, children = listOf(TreeChild(1))),
                TreeFamily(11, husband = 4, wife = 5, children = listOf(TreeChild(2), TreeChild(6))),
                TreeFamily(12, husband = 6, wife = 7, children = listOf(TreeChild(3))),
            ),
        ),
    )

    @Test
    fun ancestorsByTheirNumbers() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        assertEquals(
            listOf(2 to 2, 4 to 4, 5 to 5, 3 to 3, 6 to 6, 4 to 12, 5 to 13),
            layout.segments.map { it.id to it.number },
        )
        // The unknown mother without parents says nothing
        assertTrue(layout.segments.none { it.id == 7 })
        assertEquals(4, layout.generations)
    }

    @Test
    fun aPedigreeCollapseIsMarked() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        assertEquals(listOf(CollapseNote("¹", listOf("Arthur Smith", "Alice Brown"), 2)), layout.notes)
        val arthur = layout.segments.filter { it.id == 4 }
        assertTrue(arthur.all { segment -> segment.glyphs.any { it.text == "¹" } || segment.lines.any { it.text.endsWith("¹") } })
    }

    @Test
    fun theFatherLeftTheMotherRight() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        val (father, mother) = layout.segments.filter { it.number <= 3 }
        fun mid(s: PedigreeSegment) = ((s.a0 + s.a1) / 2) % 360f
        assertTrue(mid(father) in 180f..360f, "father at ${mid(father)}")
        assertTrue(mid(mother) in 0f..180f, "mother at ${mid(mother)}")
        assertTrue(abs(father.a1 - father.a0 + mother.a1 - mother.a0 - 360f) < 0.01f)
        assertEquals(father.a1, mother.a0)
        // A grandparent lies within the angles of their child
        val george = layout.segments.single { it.id == 6 }
        assertTrue(george.a0 >= mother.a0 - 0.01f && george.a1 <= mother.a1 + 0.01f)
    }

    @Test
    fun whatIsShownFits() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        assertTrue(layout.segments.all { it.glyphs.isNotEmpty() || it.lines.isNotEmpty() })
        for (segment in layout.segments) {
            assertTrue(segment.r1 <= PEDIGREE_RADIUS + 0.01f)
            for (glyph in segment.glyphs) {
                assertTrue(glyph.radius > segment.r0 && glyph.radius < segment.r1, "${glyph.text} of ${segment.id} in its ring")
                val a = (((glyph.angle - segment.a0) % 360f) + 360f) % 360f
                assertTrue(a < segment.a1 - segment.a0, "${glyph.text} of ${segment.id} within its angles")
            }
        }
    }

    @Test
    fun theMiddleHasTheNameOverTwoLines() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        assertEquals(listOf("Peter", "Smith", "* 1950"), layout.center.map { it.text })
    }

    @Test
    fun nameLinesKeepTheSurnameTogether() {
        assertEquals(
            listOf(listOf("Mary Ann van Dyke"), listOf("Mary Ann", "van Dyke"), listOf("Mary van Dyke"), listOf("Mary", "van Dyke")),
            nameLines("Mary Ann van Dyke", "Dyke"),
        )
        assertEquals(listOf(listOf("Mary Ann Smith"), listOf("Mary Ann", "Smith")), nameLines("Mary_Ann Smith", "Smith"))
        assertEquals(listOf(listOf("Ken")), nameLines("Ken", null))
    }

    @Test
    fun atMostEightGenerations() {
        val individuals = (1..12).map { person(it, "Father$it Fisher") }
        val families = (1..11).map { TreeFamily(100 + it, husband = it + 1, children = listOf(TreeChild(it))) }
        val layout = pedigreeChartLayout(Genealogy(TreeResponse(individuals, families)), 1, width)!!
        assertEquals(PEDIGREE_GENERATIONS, layout.generations)
        assertEquals((2..PEDIGREE_GENERATIONS).toList(), layout.segments.map { it.id })
        // A single line of fathers: each the whole circle
        assertTrue(layout.segments.all { abs(it.a1 - it.a0 - 360f) < 0.01f })
    }

    @Test
    fun withoutParentsOnlyTheMiddle() {
        val layout = pedigreeChartLayout(genealogy, 4, width)!!
        assertTrue(layout.segments.isEmpty())
        assertEquals(listOf("Arthur", "Smith", "1890–1960"), layout.center.map { it.text })
        assertNull(pedigreeChartLayout(genealogy, 99, width))
    }

    @Test
    fun aTapFindsTheSegmentAlsoPast360() {
        val layout = pedigreeChartLayout(genealogy, 1, width)!!
        val father = layout.segments.first()
        val mid = (father.a0 + father.a1) / 2
        assertEquals(2, layout.segmentAt((father.r0 + father.r1) / 2, mid % 360f)?.id)
        val mother = layout.segments.single { it.number == 3 }
        assertEquals(3, layout.segmentAt((mother.r0 + mother.r1) / 2, ((mother.a0 + mother.a1) / 2) % 360f)?.id)
        assertNull(layout.segmentAt(PEDIGREE_RADIUS + 1f, 0f))
    }
}
