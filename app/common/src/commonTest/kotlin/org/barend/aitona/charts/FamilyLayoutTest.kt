package org.barend.aitona.charts

import org.barend.aitona.person.Crop
import org.barend.aitona.person.USE_ANCESTORS
import org.barend.aitona.person.USE_FAMILY
import org.barend.aitona.tree.Genealogy
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeEvent
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.tree.TreeIndividual
import org.barend.aitona.tree.TreeName
import org.barend.aitona.tree.TreePortrait
import org.barend.aitona.tree.TreeResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FamilyLayoutTest {
    /** Every character half an em wide; bold a little wider */
    private val width = TextWidth { text, isBold -> text.length * if (isBold) 0.58f else 0.5f }

    private val portrait = TreePortrait("a".repeat(64), Crop(0.1, 0.1, 0.3, 0.4))

    private fun person(id: Int, name: String, born: Int? = null, died: Int? = null, sex: String? = null, portrait: TreePortrait? = null) =
        TreeIndividual(
            id, name, name.substringAfterLast(' '), sex,
            birth = born?.let { TreeEvent("1 JAN $it", sortDate = "${it}0101e") },
            death = died?.let { TreeEvent("2 FEB $it", sortDate = "${it}0202e") },
            portrait = portrait,
        )

    /**
     * John (1) married Mary (2) and later Alice (3). With Mary: Peter (4, married to Ann, 5, with
     * their son Tom, 6) and Susan (7) and Kate (8), who have no partner. With Alice: Ken (9),
     * with a portrait but no partner. And a child of John alone: Bob (10).
     */
    private val genealogy = Genealogy(
        TreeResponse(
            listOf(
                person(1, "John Smith", 1900, 1970, "M"), person(2, "Mary Brown", 1902, 1940, "F"),
                person(3, "Alice White", 1910, 1990, "F"), person(4, "Peter Smith", 1925, sex = "M"),
                person(5, "Ann Green", 1927, sex = "F"), person(6, "Tom Smith", 1950, sex = "M"),
                person(7, "Susan Smith", 1928, 1929, "F"), person(8, "Kate Smith", 1923, sex = "F"),
                person(9, "Ken Smith", 1945, sex = "M", portrait = portrait), person(10, "Bob Smith", 1935, sex = "M"),
            ),
            listOf(
                TreeFamily(20, husband = 1, wife = 2, children = listOf(TreeChild(7), TreeChild(4), TreeChild(8)), marriages = listOf(TreeEvent("12 MAY 1922"))),
                TreeFamily(21, husband = 1, wife = 3, children = listOf(TreeChild(9))),
                TreeFamily(22, husband = 1, children = listOf(TreeChild(10))),
                TreeFamily(23, husband = 4, wife = 5, children = listOf(TreeChild(6))),
            ),
        ),
    )

    @Test
    fun thePersonFirstThenThePartners() {
        val layout = familyLayout(genealogy, 1, width)!!
        val john = layout.cards.first()
        assertEquals(listOf(1, 2, 3), john.slots.map { it.id })
        assertEquals(listOf("John Smith", "* 1 Jan 1900", "† 2 Feb 1970"), john.slots[0].lines.map { it.text })
        // Mary's marriage under her caption; Alice has none
        assertEquals("⚭ 12 May 1922", john.slots[1].lines.last().text)
        assertEquals("† 2 Feb 1990", john.slots[2].lines.last().text)
    }

    @Test
    fun childrenHangFromTheirParentsPhoto() {
        val layout = familyLayout(genealogy, 1, width)!!
        val john = layout.cards.first()
        val peter = layout.cards.first { it.slots.first().id == 4 }
        val ken = layout.cards.first { it.slots.first().id == 9 }
        val bob = layout.groups.first { group -> group.entries.any { it.id == 10 } }
        fun dropsTo(x: Float) = layout.lines.any { it.x0 == x && it.x1 == x && it.y1 == peter.y }
        // A vertical line from each partner's photo, and down to each child's person
        assertTrue(layout.lines.any { it.x0 == john.slots[1].centerX && it.y0 == john.y + john.h })
        assertTrue(layout.lines.any { it.x0 == john.slots[2].centerX && it.y0 == john.y + john.h })
        assertTrue(layout.lines.any { it.x0 == john.slots[0].centerX && it.y0 == john.y + john.h })
        assertTrue(dropsTo(peter.slots.first().centerX))
        assertTrue(dropsTo(ken.slots.first().centerX))
        assertTrue(dropsTo(bob.x + bob.w / 2))
        // Mary's children left of Alice's, left of John's own
        assertTrue(peter.x < ken.x && ken.x < bob.x)
    }

    @Test
    fun childrenWithoutPartnerChildrenOrPortraitAreGrouped() {
        val layout = familyLayout(genealogy, 1, width)!!
        // Kate and Susan, by birth, after Peter; Ken has a portrait: a card of his own
        val group = layout.groups.first { group -> group.entries.any { it.id == 7 } }
        assertEquals(listOf(8, 7), group.entries.map { it.id })
        assertEquals(listOf("Susan Smith", "* 1 Jan 1928", "† 2 Feb 1929"), group.entries[1].lines.map { it.text })
        assertTrue(group.entries[1].y > group.entries[0].y)
        assertEquals(listOf("Kate Smith", "* 1 Jan 1923"), group.entries[0].lines.map { it.text })
        val peter = layout.cards.first { it.slots.first().id == 4 }
        assertTrue(peter.x < group.x)
        assertEquals(portrait, layout.cards.first { it.slots.first().id == 9 }.slots.first().portrait)
        assertEquals(listOf(portrait), layout.portraits)
    }

    @Test
    fun theCardIsCenteredOverItsChildren() {
        // Peter with Ann, and Tom (grouped: no partner, children or portrait) below them
        val layout = familyLayout(genealogy, 4, width)!!
        val peter = layout.cards.single()
        val tom = layout.groups.single()
        assertEquals(listOf(6), tom.entries.map { it.id })
        assertEquals(peter.x + peter.w / 2, tom.x + tom.w / 2)
        assertTrue(tom.y > peter.y + peter.h)
        assertEquals(layout.width, peter.w)
    }

    @Test
    fun twoToSixGenerations() {
        // John and his children; Peter's son Tom only as a count
        val two = familyLayout(genealogy, 1, width, generations = 2)!!
        assertEquals(2, (two.cards.map { it.y } + two.groups.map { it.y }).distinct().size)
        assertEquals(1, two.cards.first { it.slots.first().id == 4 }.more)
        assertEquals(two, familyLayout(genealogy, 1, width, generations = 1))
        assertEquals(familyLayout(genealogy, 1, width, generations = 6), familyLayout(genealogy, 1, width, generations = 8))
    }

    @Test
    fun theLastRowCountsTheChildrenNotShown() {
        // Peter's line: Peter, Tom; with 3 generations from John, Tom is the last; from a deeper
        // tree the count shows. Here: John with generations 3 shows Tom, who has no children.
        val deeper = Genealogy(
            TreeResponse(
                listOf(person(1, "John Smith"), person(2, "Peter Smith"), person(3, "Tom Smith"), person(4, "Ann Smith"), person(5, "Jim Smith")),
                listOf(
                    TreeFamily(20, husband = 1, children = listOf(TreeChild(2))),
                    TreeFamily(21, husband = 2, children = listOf(TreeChild(3))),
                    TreeFamily(22, husband = 3, children = listOf(TreeChild(4), TreeChild(5))),
                ),
            ),
        )
        val layout = familyLayout(deeper, 1, width, generations = 3)!!
        val tom = layout.cards.first { it.slots.first().id == 3 }
        assertEquals(2, tom.more)
        assertTrue(layout.groups.isEmpty())
    }

    @Test
    fun longNamesAreShortenedToFit() {
        val long = Genealogy(TreeResponse(listOf(person(1, "Johannes Wilhelmus Theodorus van_der_Berg")), emptyList()))
        val lines = familyLayout(long, 1, width)!!.cards.single().slots.single().lines.map { it.text }
        assertEquals(listOf("Johannes", "van der Berg"), lines)
    }

    @Test
    fun fullDatesShrinkToFit() {
        val dates = TreeIndividual(
            1, "John Smith", "Smith",
            birth = TreeEvent("BET 12 SEP 1850 AND 13 OCT 1851"), death = TreeEvent(place = "London"),
        )
        val lines = familyLayout(Genealogy(TreeResponse(listOf(dates), emptyList())), 1, width)!!.cards.single().slots.single().lines
        assertEquals(listOf("John Smith", "* between 12 Sep 1850 and 13 Oct 1851", "†"), lines.map { it.text })
        assertTrue(lines[1].size < 5f && lines[1].size >= 3.5f)
        assertEquals(5f, lines[2].size)
    }

    @Test
    fun theChartsNamesAndWhoIsLeftOut() {
        val checked = Genealogy(
            TreeResponse(
                listOf(
                    person(1, "John Smith").copy(names = listOf(TreeName("J. Smith", "Smith", "fan, family"))),
                    person(2, "Mary Brown").copy(useIn = "-family"),
                    person(3, "Alice White"),
                    person(4, "Peter Smith", portrait = portrait),
                ),
                listOf(
                    TreeFamily(20, husband = 1, wife = 2, children = listOf(TreeChild(4))),
                    TreeFamily(21, husband = 1, wife = 3),
                ),
            ),
        )
        val layout = familyLayout(checked.shownIn(USE_FAMILY, 1), 1, width)!!
        val john = layout.cards.first()
        // Mary left out: her son hangs from John
        assertEquals(listOf(1, 3), john.slots.map { it.id })
        assertEquals("J. Smith", john.slots[0].lines.first().text)
        assertTrue(layout.cards.any { card -> card.slots.first().id == 4 })
        // The ancestors use the main name, and the root is shown even when left out
        assertEquals("John Smith", checked.shownIn(USE_ANCESTORS, 1)[1]?.name)
        assertEquals("Mary Brown", checked.shownIn(USE_FAMILY, 2)[2]?.name)
        assertNull(checked.shownIn(USE_FAMILY, 1)[2])
    }

    @Test
    fun aTapFindsWho() {
        val layout = familyLayout(genealogy, 1, width)!!
        val john = layout.cards.first()
        val alice = john.slots[2]
        assertEquals(3, layout.idAt(alice.centerX, alice.captionTop))
        val group = layout.groups.first { group -> group.entries.any { it.id == 7 } }
        assertEquals(7, layout.idAt(group.x + 1f, group.entries[1].y + 1f))
        assertEquals(8, layout.idAt(group.x + 1f, group.y + 0.5f))
        assertNull(layout.idAt(-5f, -5f))
    }

    @Test
    fun unknownIndividual() {
        assertNull(familyLayout(genealogy, 99, width))
    }

    @Test
    fun aSecondMarriageAndADivorceAreShown() {
        // Ann and Mary (two women) married in 1925, divorced in 1928, and married again in 1930
        val women = Genealogy(
            TreeResponse(
                listOf(person(1, "Ann Green", 1900, sex = "F"), person(2, "Mary Brown", 1902, sex = "F")),
                listOf(
                    TreeFamily(
                        30, husband = 1, wife = 2,
                        marriages = listOf(TreeEvent("1 JAN 1925"), TreeEvent("5 MAY 1930")),
                        divorces = listOf(TreeEvent("2 FEB 1928")),
                    ),
                ),
            ),
        )
        val layout = familyLayout(women, 1, width)!!
        // More than two events: the second line holds the rest
        assertEquals(listOf("⚭ 1 Jan 1925", "⚭ 5 May 1930 ÷ 2 Feb 1928"), layout.cards.first().slots[1].lines.takeLast(2).map { it.text })
    }

    @Test
    fun aDivorceWithoutADateIsASymbol() {
        assertEquals(listOf("÷"), familyEventTexts(TreeFamily(1, divorces = listOf(TreeEvent(null)))))
        assertEquals(emptyList(), familyEventTexts(null))
    }
}
