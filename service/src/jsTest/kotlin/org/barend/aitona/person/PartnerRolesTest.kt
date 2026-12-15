package org.barend.aitona.person

import org.barend.aitona.importer.Schema as S
import kotlin.test.Test
import kotlin.test.assertEquals

class PartnerRolesTest {
    @Test
    fun aCoupleOfOneSexAreHusbandAndHusbandOrWifeAndWife() {
        assertEquals(S.ROLE_HUSB, otherPartnerRole(S.ROLE_HUSB, "M", "M"))
        assertEquals(S.ROLE_WIFE, otherPartnerRole(S.ROLE_WIFE, "F", "F"))
    }

    @Test
    fun aCoupleOfTwoSexesHasAHusbandAndAWife() {
        assertEquals(S.ROLE_WIFE, otherPartnerRole(S.ROLE_HUSB, "M", "F"))
        assertEquals(S.ROLE_HUSB, otherPartnerRole(S.ROLE_WIFE, "F", "M"))
    }

    @Test
    fun anUnknownSexGetsTheOppositeRole() {
        assertEquals(S.ROLE_WIFE, otherPartnerRole(S.ROLE_HUSB, "M", null))
        assertEquals(S.ROLE_WIFE, otherPartnerRole(S.ROLE_HUSB, null, null))
        assertEquals(S.ROLE_HUSB, otherPartnerRole(S.ROLE_WIFE, null, "U"))
    }
}
