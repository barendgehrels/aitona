package org.barend.aitona.importer

/**
 * One logical GEDCOM line, with CONT/CONC lines already merged into [afterCode].
 *
 * As in the original importer, [code] is the first token after the level and
 * [afterCode] the rest: for `0 @I1@ INDI` code is `@I1@` and afterCode `INDI`;
 * for `1 NAME John /Doe/` code is `NAME` and afterCode `John /Doe/`.
 */
data class GedcomLine(
    val level: Int,
    /** Physical line number in the file (1-based), for messages */
    val line: Int,
    val code: String,
    val afterCode: String,
)

data class GedcomCounts(val individuals: Int, val families: Int, val referencesWithoutType: Int)

class GedcomLines(val lines: List<GedcomLine>, val counts: GedcomCounts, val messages: List<String>)

object GedcomReader {
    fun read(text: String): GedcomLines {
        val result = ArrayList<GedcomLine>()
        val messages = mutableListOf<String>()
        var individuals = 0
        var families = 0
        var refnWithoutType = 0

        val physical = text.removePrefix("﻿").split("\r\n", "\n", "\r")
        for ((i, raw) in physical.withIndex()) {
            val s = raw.trimStart()
            if (s.isEmpty()) continue

            var p = 0
            while (p < s.length && s[p].isDigit()) p++
            if (p == 0) {
                messages.add("$LINE ${i + 1}: invalid line '$s' ignored")
                continue
            }
            val level = s.substring(0, p).toInt()
            val rest = if (p < s.length && s[p] == ' ') s.substring(p + 1) else s.substring(p)
            val space = rest.indexOf(' ')
            val code = if (space >= 0) rest.substring(0, space) else rest
            val afterCode = if (space >= 0) rest.substring(space + 1) else ""

            if ((code == "CONT" || code == "CONC") && result.isNotEmpty()) {
                val previous = result.last()
                val separator = if (code == "CONT") "\n" else ""
                result[result.size - 1] = previous.copy(afterCode = previous.afterCode + separator + afterCode)
                continue
            }

            val line = GedcomLine(level, i + 1, code, afterCode)
            result.add(line)

            // Report how many individuals/families there are and whether there are
            // REFN tags without TYPE (to choose a default reference type)
            if (level == 0) {
                if (afterCode == "INDI") individuals++
                else if (afterCode == "FAM") families++
            } else if (level == 1 && code == "REFN") {
                val next = physical.getOrNull(i + 1)
                if (next == null || !next.contains(" TYPE ")) refnWithoutType++
            }
        }
        return GedcomLines(result, GedcomCounts(individuals, families, refnWithoutType), messages)
    }
}
