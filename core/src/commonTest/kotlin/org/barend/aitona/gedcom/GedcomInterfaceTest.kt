package org.barend.aitona.gedcom

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class GedcomInterfaceTest {
    @Test
    fun importResponseRoundTrip() {
        val response = ImportResponse(3, 2, 8, 1, 0, 91, listOf("Line 19, not supported: 0 @U1@ SUBM"), 1)
        val json = Json.encodeToString(response)
        assertEquals(response, Json.decodeFromString<ImportResponse>(json))
    }
}

class MarkTagTest {
    @Test
    fun lettersDigitsDashAndUnderscoreOnly() {
        kotlin.test.assertTrue(isValidMarkTag("bach_2026-11"))
        kotlin.test.assertFalse(isValidMarkTag(""))
        kotlin.test.assertFalse(isValidMarkTag("with space"))
        kotlin.test.assertFalse(isValidMarkTag("x'; DROP TABLE gc_INDI"))
        kotlin.test.assertFalse(isValidMarkTag("a".repeat(MARK_TAG_MAX_LENGTH + 1)))
    }
}
