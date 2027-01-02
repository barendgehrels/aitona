package org.barend.aitona.gedcom

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.importer.ExportOptions
import org.barend.aitona.importer.GedcomExporter
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class ExportTest {
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 SEX M
        1 BIRT
        2 DATE 2 OCT 1822
        2 PLAC Weston
        3 MAP
        4 LATI N41.2
        4 LONG W73.380556
        1 FAMS @F1@
        1 NOTE A note
        2 CONT on two lines
        0 @I2@ INDI
        1 NAME Ken /Johnson/
        1 FAMC @F1@
        2 PEDI adopted
        0 @F1@ FAM
        1 HUSB @I1@
        1 CHIL @I2@
        1 SOUR @S1@
        2 PAGE 12
        0 @S1@ SOUR
        1 TITL Church book
        1 CHAN
        2 DATE 28 AUG 2002
        3 TIME 10:15:00
        0 TRLR
    """.trimIndent()

    @Test
    fun exportFromD1IsTheExportOfTheImport() = GlobalScope.promise {
        val imported = GedcomImporter().import(gedcom).database
        val db = fakeD1()
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        val fromD1 = exportGedcom(db, "2026-12-06", "aitona-2026-12-06.ged")
        val fromImport = GedcomExporter(imported::rows, ExportOptions("6 DEC 2026", "aitona-2026-12-06.ged")).export()
        assertEquals(fromImport, fromD1)
        assertTrue("4 LONG W73.380556" in fromD1.lines())
        assertTrue("2 PEDI adopted" in fromD1.lines())
    }

    @Test
    fun fileNames() {
        assertEquals("aitona-2026-12-06.ged", exportFileName("2026-12-06"))
        assertEquals("aitona-2026-12-06.ged", fileNameOfDisposition("attachment; filename=\"aitona-2026-12-06.ged\""))
        assertEquals(null, fileNameOfDisposition(null))
    }

    @Test
    fun theQueryOfAnExportIsParsedBack() {
        val request = ExportRequest(ExportScope.DESCENDANTS, person = 12, media = true, notes = false, sources = true)
        assertEquals("?scope=descendants&person=12&media=1&notes=0&sources=1", request.query())
        val parameters = request.query().removePrefix("?").split("&").associate { it.substringBefore('=') to it.substringAfter('=') }
        assertEquals(request, exportRequestOf { parameters[it] })
        assertEquals(ExportRequest(), exportRequestOf { null })
    }
}
