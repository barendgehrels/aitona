package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CitationsInterfaceTest {
    @Test
    fun aCitationHasASourceAndAOneLinePage() {
        assertNull(citationProblem(CitationEdit(source = 2, page = "p. 12", quality = "3")))
        assertNull(citationProblem(CitationEdit(id = 5)))   // a change keeps its source
        assertEquals(EditProblem.CITATION_NO_SOURCE, citationProblem(CitationEdit(page = "p. 12")))
        assertEquals(EditProblem.CITATION_PAGE_INVALID, citationProblem(CitationEdit(source = 2, page = "p. 12\np. 13")))
        assertEquals(EditProblem.CITATION_PAGE_INVALID, citationProblem(CitationEdit(source = 2, page = "x".repeat(MAX_CITATION_PAGE_LENGTH + 1))))
        assertEquals(EditProblem.CITATION_QUALITY_INVALID, citationProblem(CitationEdit(source = 2, quality = "4")))
    }
}
