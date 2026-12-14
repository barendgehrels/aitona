package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.event_birt
import org.barend.aitona.resources.event_even
import org.barend.aitona.resources.event_with
import org.barend.aitona.resources.event_age
import org.barend.aitona.resources.name_marnm
import org.barend.aitona.resources.name_name
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import kotlin.test.Test
import kotlin.test.assertEquals

class PersonTextTest {
    @Test
    fun eventTitles() {
        assertEquals(uiText(Res.string.event_birt), eventTitle(PersonEvent(1, "BIRT")))
        assertEquals(UiText.Plain("Graduation"), eventTitle(PersonEvent(1, "EVEN", type = "Graduation")))
        assertEquals(uiText(Res.string.event_even), eventTitle(PersonEvent(1, "EVEN")))
        assertEquals(UiText.Plain("_MILT"), eventTitle(PersonEvent(1, "_MILT")))
    }

    @Test
    fun eventLines() {
        val occupation = PersonEvent(1, "OCCU", attribute = "organist", date = "1703", place = "Arnstadt",
            type = "", notes = listOf(PersonNote(text = "In the New Church")))
        assertEquals("1703, Arnstadt", eventWhenAndWhere(occupation))
        assertEquals(listOf(UiText.Plain("organist"), UiText.Plain("In the New Church")), eventDetails(occupation, null))
        val marriage = PersonEvent(2, "MARR", date = "17 Oct 1707", age = "22y", family = 1)
        assertEquals(listOf(uiText(Res.string.event_with, "Maria Barbara Bach"), uiText(Res.string.event_age, "22y")), eventDetails(marriage, "Maria Barbara Bach"))
        assertEquals("", eventWhenAndWhere(PersonEvent(3, "BURI", date = " ")))
    }

    @Test
    fun namesAndIds() {
        assertEquals("Dr. Anna Smith Jr. \"Annie\"",
            fullName(PersonName(name = "Anna Smith", prefix = "Dr.", suffix = "Jr.", nickname = "Annie")))
        assertEquals("Mary Ann van Beethoven \"Mary Ann\"",
            fullName(PersonName(name = "Mary_Ann van_Beethoven", nickname = "Mary_Ann")))
        assertEquals(uiText(Res.string.name_marnm), nameLabel(PersonName(code = "_MARNM")))
        assertEquals(uiText(Res.string.name_name), nameLabel(PersonName()))
        assertEquals("Id 12 · @I12@ · RIN 7 · REFN 3a (user) · REFN 4",
            idLine(PersonResponse(12, xrefId = "@I12@", rin = "7",
                refns = listOf(PersonRefn("3a", "user"), PersonRefn("4"), PersonRefn(null)))))
    }
}
