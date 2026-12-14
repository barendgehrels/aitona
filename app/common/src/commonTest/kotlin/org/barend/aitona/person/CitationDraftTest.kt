package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CitationDraftTest {
    private val church = PersonCitation(40, 1, "Church book", "p. 12", "3")

    @Test
    fun allCitationsInGroups() {
        val note = PersonNote(5, "Organist in Weston, and later in Easton too", cited = listOf(PersonCitation(43, 2, "Census")))
        val person = PersonResponse(
            1,
            names = listOf(PersonName(10, cited = listOf(PersonCitation(41, 1, "Church book")))),
            events = listOf(PersonEvent(20, "BIRT", cited = listOf(church, PersonCitation(42, 2, "Census")))),
            notes = listOf(note),
            cited = listOf(PersonCitation(44, 2, "Census", "folio 7")),
        )
        val items = allCitations(person)
        assertEquals(listOf(44, 41, 40, 42, 43), items.map { it.citation.id })
        assertEquals(CitationTarget(note = 5), items.last().target)
        assertTrue(canMoveCitation(items, 2, up = false))
        assertFalse(canMoveCitation(items, 1, up = true))
        assertEquals(
            listOf(CitationTarget(), CitationTarget(name = 10), CitationTarget(event = 20), CitationTarget(note = 5)),
            citationTargets(person),
        )
        assertEquals("Census, folio 7", citationText(items.first().citation))
        assertEquals("Organist in Weston, and later in Easton…", noteBeginning(note))
    }

    @Test
    fun aNewCitationNeedsASource() {
        val draft = CitationDraft.new(1)
        assertNotNull(draft.problem)
        val chosen = draft.copy(source = 1, page = " p. 3 ", target = CitationTarget(note = 5))
        assertNull(chosen.problem)
        assertEquals(CitationEdit(null, 1, " p. 3 ", "", note = 5), chosen.edit)
    }

    @Test
    fun changedOnlyWhenPageOrQualityChanged() {
        val draft = CitationDraft.of(1, CitationItem(church, CitationTarget(event = 20)))
        assertFalse(draft.isChanged)
        assertFalse(draft.copy(page = "p. 12 ").isChanged)
        assertTrue(draft.copy(quality = "2").isChanged)
        assertEquals("Church book", draft.sourceTitle)
    }

    @Test
    fun searchingSources() {
        val sources = listOf(SourceSummary(1, "Church book", "J. Smith"), SourceSummary(2, abbreviation = "Census 1850"))
        assertEquals(listOf(2), searchSources(sources, "census").map { it.id })
        assertEquals(listOf(1), searchSources(sources, "book smith").map { it.id })
        assertEquals(2, searchSources(sources, " ").size)
        assertEquals("Church book (J. Smith)", sourceTitle(sources[0]))
        assertEquals("Census 1850", sourceTitle(sources[1]))
    }
}
