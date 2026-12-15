package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.event_birt
import org.barend.aitona.resources.event_even
import org.barend.aitona.resources.event_husband_age
import org.barend.aitona.resources.event_marr
import org.barend.aitona.resources.event_registered_partnership
import org.barend.aitona.resources.event_wife_age
import org.barend.aitona.tree.FamilyPartners
import org.barend.aitona.tree.RelationLink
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
    fun theAgesOfAFamilyAreNamedBySexOfThePartner() {
        val marriage = PersonEvent(6, "MARR", husbandAge = "30y", wifeAge = "28y", family = 1)
        val women = FamilyPartners(RelationLink(2, "Ann", "F"), RelationLink(3, "Kate", "F"))
        assertEquals(listOf(uiText(Res.string.event_wife_age, "30y"), uiText(Res.string.event_wife_age, "28y")), eventDetails(marriage, null, women))
        val men = FamilyPartners(RelationLink(2, "Tom", "M"), RelationLink(3, "Jim", "M"))
        assertEquals(listOf(uiText(Res.string.event_husband_age, "30y"), uiText(Res.string.event_husband_age, "28y")), eventDetails(marriage, null, men))
    }

    @Test
    fun aRegisteredPartnershipHasItsOwnTitleAndNoTypeLine() {
        val partnership = PersonEvent(4, "MARR", type = "registered partnership", date = "12 Mar 2001", place = "Amsterdam", family = 1)
        assertEquals(uiText(Res.string.event_registered_partnership), eventTitle(partnership))
        assertEquals(emptyList(), eventDetails(partnership, null))
        // Another marriage type stays as written, under the title Marriage
        val religious = PersonEvent(5, "MARR", type = "religious", family = 1)
        assertEquals(uiText(Res.string.event_marr), eventTitle(religious))
        assertEquals(listOf(UiText.Plain("religious")), eventDetails(religious, null))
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
