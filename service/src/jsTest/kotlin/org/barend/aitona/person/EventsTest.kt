package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import org.barend.aitona.testing.historyRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class EventsTest {
    private val changed = "2026-12-06 12:00:00"

    /** John (1) married to Mary (2) in family 1, Peter (3) elsewhere */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 BIRT
        2 DATE 2 OCT 1822
        2 PLAC Weston
        3 MAP
        4 LATI N41.2
        4 LONG W73.38
        2 SOUR @S1@
        3 PAGE 12
        2 ADDR Main Street 1
        1 FAMS @F1@
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 FAMS @F1@
        0 @I3@ INDI
        1 NAME Peter /Smith/
        1 DEAT
        2 DATE 1900
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 MARR
        2 DATE 1850
        0 @S1@ SOUR
        1 TITL Church book
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        return db
    }

    private suspend fun person(db: D1Database, id: Int): PersonResponse {
        val row: dynamic = db.prepare(PersonQuery.SQL).bind(id).first<Any>().await() ?: fail("no row")
        return serviceJson.decodeFromString<PersonResponse>(row.person as String)
    }

    private suspend fun count(db: D1Database, sql: String): Int {
        val row: dynamic = db.prepare("SELECT count(*) AS n FROM $sql").first<Any>().await()
        return row.n as Int
    }

    private suspend fun status(block: suspend () -> Unit): Int? =
        (runCatching { block() }.exceptionOrNull() as? ServiceException)?.status

    @Test
    fun addChangeAndDelete() = GlobalScope.promise {
        val db = database()
        val birth = person(db, 1).events.single { it.code == "BIRT" }
        assertEquals(1, birth.citations)

        // A new occupation, with only an age: sorted after the birth
        saveEvent(db, EventRequest(1, EventEdit(code = "OCCU", attribute = "Organist", age = "28y")), changed)
        val occupation = person(db, 1).events.single { it.code == "OCCU" }
        assertEquals("Organist", occupation.attribute)
        assertTrue(occupation.sortDate!! > birth.sortDate!!)

        // The birth changed: a numeric date, another place (without the old coordinates); its source stays
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "3-10-1822", place = "Easton")), changed)
        val changedBirth = person(db, 1).events.single { it.code == "BIRT" }
        assertEquals("3 OCT 1822", changedBirth.date)
        assertEquals("Easton", changedBirth.place)
        assertEquals(1, changedBirth.citations)
        assertEquals(0, count(db, "gc_EVEN WHERE id = ${birth.id} AND gcLATI IS NOT NULL"))
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))

        // Deleted: with its citation and address
        deleteEvent(db, DeleteEventRequest(1, birth.id), changed)
        assertNull(person(db, 1).events.firstOrNull { it.code == "BIRT" })
        assertEquals(0, count(db, "gc_CIT"))
        assertEquals(0, count(db, "gc_ADDR"))
        assertEquals(0, count(db, "link_EVEN_CIT"))
    }

    @Test
    fun theHistorySaysWhoChangedWhat() = GlobalScope.promise {
        val db = database()
        val birth = person(db, 1).events.single { it.code == "BIRT" }
        saveEvent(db, EventRequest(1, EventEdit(code = "OCCU", attribute = "Organist", age = "28y")), changed, userId = 7)
        val occupation = person(db, 1).events.single { it.code == "OCCU" }
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "2 OCT 1822", place = "Easton")), changed, userId = 7)
        // Saved unchanged: nothing to say
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "2 OCT 1822", place = "Easton")), changed, userId = 8)
        deleteEvent(db, DeleteEventRequest(1, birth.id), changed, userId = 8)
        assertEquals(
            listOf(
                "7 insert gc_EVEN ${occupation.id} attribute, age",
                "7 update gc_EVEN ${birth.id} place",
                "8 delete gc_EVEN ${birth.id} null",
            ),
            historyRows(db),
        )
        assertEquals(3, count(db, "ai_edit_history WHERE at = '2026-12-06T12:00:00Z'"))
    }

    @Test
    fun familyEvents() = GlobalScope.promise {
        val db = database()
        saveEvent(db, EventRequest(2, EventEdit(family = 1, code = "DIV", date = "1870")), changed)
        // Both partners see it
        assertEquals(1, person(db, 1).events.single { it.code == "DIV" }.family)
        val marriage = person(db, 2).events.single { it.code == "MARR" }
        saveEvent(db, EventRequest(2, EventEdit(id = marriage.id, code = "MARR", date = "ABT 1851")), changed)
        assertEquals("ABT 1851", person(db, 1).events.single { it.code == "MARR" }.date)
        assertEquals(1, count(db, "gc_FAM WHERE id = 1 AND gcCHAN = '$changed'"))
        // Not a family of Peter's
        assertEquals(409, status { saveEvent(db, EventRequest(3, EventEdit(family = 1, code = "MARR")), changed) })
        // A family event needs a family
        assertEquals(400, status { saveEvent(db, EventRequest(1, EventEdit(code = "MARR")), changed) })
    }

    @Test
    fun theAgesOfHusbandAndWife() = GlobalScope.promise {
        val db = database()
        // Without a date, sorted from the birth of the husband (2 OCT 1822) and his age
        saveEvent(db, EventRequest(2, EventEdit(family = 1, code = "ENGA", husbandAge = "25y", wifeAge = "20y")), changed)
        val engagement = person(db, 2).events.single { it.code == "ENGA" }
        assertEquals("25y", engagement.husbandAge)
        assertEquals("20y", engagement.wifeAge)
        assertEquals("18471002e", engagement.sortDate)
        assertEquals(1, count(db, "ai_edit_history WHERE record_id = ${engagement.id} AND detail LIKE '%husbandAge%'"))
        saveEvent(db, EventRequest(1, EventEdit(id = engagement.id, code = "ENGA", wifeAge = "21y")), changed)
        assertEquals(null, person(db, 1).events.single { it.code == "ENGA" }.husbandAge)
        assertEquals(400, status { saveEvent(db, EventRequest(1, EventEdit(id = engagement.id, code = "ENGA", wifeAge = "young")), changed) })
        // Only a family event has them
        assertEquals(400, status { saveEvent(db, EventRequest(1, EventEdit(code = "OCCU", husbandAge = "30y")), changed) })
    }

    @Test
    fun aWrongEvent() = GlobalScope.promise {
        val db = database()
        val birth = person(db, 1).events.single { it.code == "BIRT" }
        assertFalse(birth.wrong)
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = birth.date!!, place = birth.place!!, wrong = true)), changed)
        assertTrue(person(db, 1).events.single { it.code == "BIRT" }.wrong)
        assertEquals(1, count(db, "ai_edit_history WHERE record_id = ${birth.id} AND detail = 'wrong'"))
        // Not given: left as it is
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "1823")), changed)
        assertTrue(person(db, 1).events.single { it.code == "BIRT" }.wrong)
        // A wrong birth does not sort an event by age
        saveEvent(db, EventRequest(1, EventEdit(code = "OCCU", attribute = "Organist", age = "30y")), changed)
        assertEquals("y030m000d000", person(db, 1).events.single { it.code == "OCCU" }.sortDate)
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "1823", wrong = false)), changed)
        assertFalse(person(db, 1).events.single { it.code == "BIRT" }.wrong)
    }

    @Test
    fun theTypesOfOnesOwn() = GlobalScope.promise {
        val db = database()
        assertEquals(emptyList(), ownEventTypes(db))
        saveEvent(db, EventRequest(1, EventEdit(code = "EVEN", type = "Graduation ")), changed)
        saveEvent(db, EventRequest(2, EventEdit(code = "EVEN", type = "Graduation")), changed)
        saveEvent(db, EventRequest(2, EventEdit(family = 1, code = "EVEN", type = "anniversary")), changed)
        saveEvent(db, EventRequest(3, EventEdit(code = "FACT", type = "Eye color")), changed)
        saveEvent(db, EventRequest(3, EventEdit(code = "OCCU", type = "Organist")), changed)
        assertEquals(
            listOf(OwnEventType("EVEN", "anniversary"), OwnEventType("FACT", "Eye color"), OwnEventType("EVEN", "Graduation")),
            ownEventTypes(db),
        )
    }

    @Test
    fun refused() = GlobalScope.promise {
        val db = database()
        val death = person(db, 3).events.single()
        // Someone else's event
        assertEquals(409, status { saveEvent(db, EventRequest(1, EventEdit(id = death.id, code = "DEAT")), changed) })
        assertEquals(409, status { deleteEvent(db, DeleteEventRequest(1, death.id), changed) })
        assertEquals(400, status { saveEvent(db, EventRequest(3, EventEdit(code = "DEAT", date = "yesterday")), changed) })
        assertEquals(400, status { saveEvent(db, EventRequest(3, EventEdit(code = "DEAT", age = "old")), changed) })
        assertEquals(404, status { saveEvent(db, EventRequest(99, EventEdit(code = "DEAT")), changed) })
        // A date phrase is a date
        saveEvent(db, EventRequest(3, EventEdit(code = "BURI", date = "(the day after)")), changed)
        assertEquals("(the day after)", person(db, 3).events.single { it.code == "BURI" }.date)
    }

    @Test
    fun whereAnEventIsUsed() = GlobalScope.promise {
        val db = database()
        val birth = person(db, 1).events.single { it.code == "BIRT" }
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = birth.date.orEmpty(), useIn = "-family")), changed)
        assertEquals("-family", person(db, 1).events.single { it.code == "BIRT" }.useIn)
        // Without: as it is
        saveEvent(db, EventRequest(1, EventEdit(id = birth.id, code = "BIRT", date = "1822")), changed)
        assertEquals("-family", person(db, 1).events.single { it.code == "BIRT" }.useIn)
        saveEvent(db, EventRequest(1, EventEdit(code = "BIRT", date = "1823", useIn = "family")), changed)
        assertEquals(listOf("-family", "family"), person(db, 1).events.filter { it.code == "BIRT" }.map { it.useIn })
        assertEquals(400, status { saveEvent(db, EventRequest(1, EventEdit(code = "BIRT", useIn = "fan!")), changed) })
    }
}
