package org.barend.aitona.importer

enum class CoordinateType(val max: Double) {
    LATITUDE(90.0),
    LONGITUDE(180.0),
}

/**
 * Parses a coordinate such as `N52.1234`, `52.1234N`, `52,1234`,
 * `52°7'24.2"N`, or `52 7 24.2 N`. Returns null if it is invalid.
 * S, W and Z (Dutch: zuid) give negative values. An empty string gives 0.
 */
fun parseCoordinate(input: String, type: CoordinateType): Double? {
    if (input.isEmpty()) return 0.0

    var s = input.trim()
    var locator = '?'
    fun takeLocator(index: Int) {
        if (index in s.indices && s[index].uppercaseChar() in "NESWZO") {
            locator = s[index].uppercaseChar()
            s = s.removeRange(index, index + 1)
        }
    }
    takeLocator(0)
    takeLocator(s.length - 1)
    s = s.trim()

    var negative = false
    if (s.startsWith("-")) {
        negative = true
        s = s.substring(1).trim()
    }

    val value: Double = if (s.contains(' ') || s.contains('\'') || s.contains('°')) {
        // Degree notation
        val parts = s.map { c ->
            when (c) {
                '°', '"', '\'', ':' -> ' '
                ',' -> '.'
                else -> c
            }
        }.joinToString("").split(' ').filter { it.isNotEmpty() }
        if (parts.size != 3) return null
        val d = parts[0].toDoubleOrNull() ?: return null
        val m = parts[1].toDoubleOrNull() ?: return null
        val sec = parts[2].toDoubleOrNull() ?: return null
        d + m / 60.0 + sec / 3600.0
    } else {
        s.replace(',', '.').toDoubleOrNull() ?: return null
    }

    if (value < 0.0 || value > type.max) return null
    return if (negative || locator in "SWZ") -value else value
}
