package org.barend.aitona.tree

import org.barend.aitona.person.PersonEvent
import org.barend.aitona.person.PersonResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class GenealogyTest {
    private val genealogy = Genealogy(sampleTree)

    @Test
    fun parentsFromTheNaturalFamily() {
        // Joe is a child of F1 (natural) and F2 (adopted): his parents are those of F1
        assertEquals(listOf(1, 2), genealogy.parents(3))
        assertEquals(emptyList(), genealogy.parents(1))
    }

    @Test
    fun childOfTwoFamiliesOfOneParentAppearsOnce() {
        assertEquals(listOf(TreeChild(3, adopted = false)), genealogy.children(1))
        assertEquals(listOf(TreeChild(3)), genealogy.children(2))
    }

    @Test
    fun childrenByBirthDateUndatedLast() {
        val tree = TreeResponse(
            individuals = listOf(
                TreeIndividual(1, "John Johnson", "Johnson", "M"),
                TreeIndividual(3, "Mary Smith", "Smith", "F", birth = TreeEvent(sortDate = "16150000e")),
                TreeIndividual(4, "Ken Fisher", "Fisher", "M", birth = TreeEvent(sortDate = "16040000e")),
                TreeIndividual(5, "Peter Jones", "Jones", "M"),
            ),
            families = listOf(TreeFamily(1, husband = 1, children = listOf(TreeChild(3), TreeChild(5), TreeChild(4)))),
        )
        assertEquals(listOf(4, 3, 5), Genealogy(tree).children(1).map { it.id })
    }

    @Test
    fun aCoupleWithoutParentsHasOneRoot() {
        // Same descendants: the husband
        assertEquals(listOf(1), genealogy.roots)
        assertEquals(listOf(2), genealogy.spouses)
    }

    @Test
    fun aPartnerOfSomeoneWithParentsMarriedIn() {
        // Joe (with parents) marries Kate (without)
        val tree = sampleTree.copy(
            individuals = sampleTree.individuals + TreeIndividual(4, "Kate Smith", "Smith", "F"),
            families = sampleTree.families + TreeFamily(3, husband = 3, wife = 4),
        )
        val g = Genealogy(tree)
        assertEquals(listOf(1), g.roots)
        assertEquals(listOf(4, 2), g.spouses)   // by surname: Smith, Wilson
    }

    @Test
    fun rootsAreSortedBySurnameAndName() {
        val tree = TreeResponse(
            individuals = listOf(TreeIndividual(1, "Zoe Adams", "Adams"), TreeIndividual(2, "Anna Young", "Young"),
                TreeIndividual(3, "Bob Adams", "Adams")),
            families = emptyList(),
        )
        assertEquals(listOf(3, 1, 2), Genealogy(tree).roots)
    }

    /**
     * Two branches joined by a marriage: Adam (1) x Eve (2) with Cain (3) and Abel (4); Abel has
     * a son Enos (5), who marries Ada (7), the only child of Lamech (6). One group, so one root:
     * Adam, with 3 descendants against Lamech's 1. Noah (8) is alone: a root without descendants.
     */
    private val twoBranches = TreeResponse(
        individuals = listOf(
            TreeIndividual(1, "Adam", "A", "M"), TreeIndividual(2, "Eve", "A", "F"), TreeIndividual(3, "Cain", "A", "M"),
            TreeIndividual(4, "Abel", "A", "M"), TreeIndividual(5, "Enos", "A", "M"), TreeIndividual(6, "Lamech", "L", "M"),
            TreeIndividual(7, "Ada", "L", "F"), TreeIndividual(8, "Noah", "N", "M"),
        ),
        families = listOf(
            TreeFamily(1, husband = 1, wife = 2, children = listOf(TreeChild(3), TreeChild(4))),
            TreeFamily(2, husband = 4, children = listOf(TreeChild(5))),
            TreeFamily(3, husband = 6, children = listOf(TreeChild(7))),
            TreeFamily(4, husband = 5, wife = 7),
        ),
    )

    @Test
    fun oneRootPerGroupWithTheMostDescendants() {
        val g = Genealogy(twoBranches)
        assertEquals(listOf(1, 8), g.roots)
        assertEquals(listOf(2, 6), g.spouses)
        assertEquals(3, g.descendantCount(1))
        assertEquals(1, g.descendantCount(6))
    }

    @Test
    fun rootsAreSortedByDescendants() {
        // Noah gets four sons: more descendants than Adam (3)
        val sons = (9..12).map { TreeIndividual(it, "Son $it", "N", "M") }
        val tree = twoBranches.copy(
            individuals = twoBranches.individuals + sons,
            families = twoBranches.families + TreeFamily(5, husband = 8, children = sons.map { TreeChild(it.id) }),
        )
        assertEquals(listOf(8, 1), Genealogy(tree).roots)
    }

    @Test
    fun aDescendantInTwoWaysCountsOnce() {
        // Cain marries Ada too, and they have a child: a descendant of Adam through Cain only
        val tree = twoBranches.copy(
            individuals = twoBranches.individuals + TreeIndividual(9, "Irad", "A", "M"),
            families = twoBranches.families + TreeFamily(5, husband = 3, wife = 7, children = listOf(TreeChild(9))),
        )
        val g = Genealogy(tree)
        assertEquals(4, g.descendantCount(1))
        assertEquals(2, g.descendantCount(6))   // Ada, Irad
        // Irad also a son of Enos (wrong, but possible): reached through Cain and through Abel, still once
        val twice = tree.copy(families = tree.families + TreeFamily(6, husband = 5, children = listOf(TreeChild(9))))
        assertEquals(4, Genealogy(twice).descendantCount(1))
    }

    @Test
    fun aNewRelative() {
        val genealogy = Genealogy(sampleTree)
        assertEquals(1, genealogy.birthFamily(3)?.id)   // not the adoptive family 2
        assertEquals(null, genealogy.birthFamily(1))
        // A sister of Joe in family 1, and a father of Robert in a new family
        val sister = genealogy.withRelative(TreeIndividual(4, "Ann Williams", "Williams", "F"), TreeFamily(1, 1, 2, listOf(TreeChild(3), TreeChild(4))))
        assertEquals(listOf(3, 4), sister.children(2).map { it.id })
        val father = sister.withRelative(TreeIndividual(5, "John Williams", "Williams", "M"), TreeFamily(3, husband = 5, children = listOf(TreeChild(1))))
        assertEquals(listOf(5), father.parents(1))
        assertEquals(listOf(5), father.roots)
    }

    @Test
    fun aChangedMarriageIsInTheFamilyAtOnce() {
        val genealogy = Genealogy(TreeResponse(listOf(TreeIndividual(1, "John Johnson", "Johnson", "M"), TreeIndividual(2, "Mary Brown", "Brown", "F")), listOf(TreeFamily(1, husband = 1, wife = 2))))
        val person = PersonResponse(
            1,
            events = listOf(
                PersonEvent(5, code = "MARR", date = "5 MAY 1920", sortDate = "19200505e", family = 1),
                PersonEvent(6, code = "DIV", date = "2 FEB 1925", family = 1),
                PersonEvent(7, code = "MARR", date = "9 9 1999", family = 1, wrong = true),
                PersonEvent(8, code = "BIRT", date = "1 JAN 1900"),
            ),
        )
        val family = genealogy.withFamilyEventsOf(person).family(1)!!
        assertEquals(listOf("5 MAY 1920"), family.marriages.map { it.date })
        assertEquals(listOf("2 FEB 1925"), family.divorces.map { it.date })
    }
}
