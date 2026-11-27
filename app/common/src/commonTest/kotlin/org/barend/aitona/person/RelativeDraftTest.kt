package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelativeDraftTest {
    @Test
    fun request() {
        val draft = RelativeDraft(3, RelativeKind.MOTHER, family = 7, given = " Anna ", sex = "M", birthDate = " 1850 ")
        assertFalse(draft.hasSexChoice)
        // A mother is female and goes to no chosen family
        assertEquals(AddRelativeRequest(3, RelativeKind.MOTHER, null, "Anna", "", "F", "1850"), draft.request)
        assertNull(draft.problem)
        assertNotNull(draft.copy(given = " ").problem)
        assertTrue(RelativeDraft(3, RelativeKind.CHILD).hasSexChoice)
        assertEquals(7, RelativeDraft(3, RelativeKind.CHILD, family = 7, surname = "Smith").request.family)
        assertEquals(7, RelativeDraft(3, RelativeKind.PARTNER, family = 7, surname = "Smith").request.family)
    }
}
