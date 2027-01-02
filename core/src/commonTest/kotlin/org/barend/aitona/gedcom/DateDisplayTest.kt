package org.barend.aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals

class DateDisplayTest {
    private val dutch = DateNames(
        months = listOf("jan", "feb", "mrt", "apr", "mei", "jun", "jul", "aug", "sep", "okt", "nov", "dec"),
        patterns = mapOf(
            DateModifier.EXACT to "%1\$s",
            DateModifier.ABOUT to "omstreeks %1\$s",
            DateModifier.BEFORE to "voor %1\$s",
            DateModifier.AFTER to "na %1\$s",
            DateModifier.FROM to "vanaf %1\$s",
            DateModifier.TO to "tot %1\$s",
            DateModifier.BETWEEN to "tussen %1\$s en %2\$s",
            DateModifier.FROM_TO to "van %1\$s tot %2\$s",
            DateModifier.ESTIMATED to "geschat %1\$s",
            DateModifier.CALCULATED to "berekend %1\$s",
        ),
    )

    @Test
    fun fromToInDutch() {
        assertEquals("van aug 1985 tot aug 1987", displayDate("FROM AUG 1985 TO AUG 1987", dutch))
    }

    @Test
    fun sharedPartsAreSaid() {
        assertEquals("van 1 tot 5 jan 1900", displayDate("FROM 1 JAN 1900 TO 5 JAN 1900", dutch))
        assertEquals("van 1 jan tot 5 mrt 1900", displayDate("FROM 1 JAN 1900 TO 5 MAR 1900", dutch))
        assertEquals("van mei tot jun 1900", displayDate("FROM MAY 1900 TO JUN 1900", dutch))
        assertEquals("van 1850 tot 1860", displayDate("FROM 1850 TO 1860", dutch))
        assertEquals("van 1900 tot 5 jan 1900", displayDate("FROM 1900 TO 5 JAN 1900", dutch))
    }

    @Test
    fun kindsAndUnsure() {
        assertEquals("omstreeks 1850", displayDate("ABT 1850", dutch))
        assertEquals("tussen 1850 en 1860", displayDate("BET 1850 AND 1860", dutch))
        assertEquals("voor 1 okt 1900", displayDate("BEF 1 OCT 1900", dutch))
        assertEquals("geschat 1850?", displayDate("EST 1850?", dutch))
        assertEquals("15 mei 1995", displayDate("15 MAY 1995", dutch))
        assertEquals("1850", displayDate("1850", ENGLISH_DATE_NAMES))
        assertEquals("from 1900 to 1905", displayDate("1900-1905"))
    }

    @Test
    fun otherTextIsKept() {
        assertEquals("", displayDate(""))
        assertEquals("(the day after)", displayDate("(the day after)", dutch))
        assertEquals("INT 1995 (x)", displayDate("INT 1995 (x)", dutch))
        assertEquals("12 B.C.", displayDate("12 B.C.", dutch))
    }
}
