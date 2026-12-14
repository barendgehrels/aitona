package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RelativesInterfaceTest {
    private fun child(given: String = "Peter", surname: String = "Smith", birthPlace: String = "", family: Int? = null) =
        AddRelativeRequest(individual = 1, kind = RelativeKind.CHILD, family = family, given = given, surname = surname, birthPlace = birthPlace)

    @Test
    fun aRelativeFollowsTheRulesOfTheEditors() {
        assertNull(relativeProblem(child(family = 3)))
        assertNull(relativeProblem(child(given = "", birthPlace = "London")))
        assertEquals(EditProblem.RELATIVE_NO_NAME, relativeProblem(child(given = " ", surname = "")))
        // A slash would be read back as the surname; a new line breaks the GEDCOM export
        assertEquals(EditProblem.NAME_SLASH, relativeProblem(child(given = "John/Paul")))
        assertEquals(EditProblem.NAME_ONE_LINE, relativeProblem(child(given = "a\nb")))
        assertEquals(EditProblem.NAME_TOO_LONG, relativeProblem(child(surname = "s".repeat(MAX_NAME_PART_LENGTH + 1))))
        assertEquals(EditProblem.EVENT_FIELD_ONE_LINE, relativeProblem(child(birthPlace = "a\nb")))
        assertEquals(EditProblem.EVENT_FIELD_TOO_LONG, relativeProblem(child(birthPlace = "p".repeat(MAX_EVENT_FIELD_LENGTH + 1))))
        // Only a child or a partner goes in a chosen family
        assertEquals(EditProblem.RELATIVE_FAMILY, relativeProblem(child(family = 3).copy(kind = RelativeKind.SIBLING)))
    }

    @Test
    fun aParentsSexFollowsFromTheKind() {
        assertEquals("M", relativeSex(RelativeKind.FATHER, "F"))
        assertEquals("F", relativeSex(RelativeKind.MOTHER, "U"))
        assertEquals("F", relativeSex(RelativeKind.CHILD, "F"))
        assertEquals("U", relativeSex(RelativeKind.SIBLING, "X"))
    }
}
