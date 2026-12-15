package org.barend.aitona.person

// Where a record is used, or not: a list of the outputs it is checked for, such as the charts.
// Stored in the column use_in of gc_INDI, gc_NAME, gc_EVEN and gc_NOTE, and in GEDCOM as the
// custom tag _USE under the record ("2 _USE fan, family", "1 _USE -family"):
//   - a name checked for an output is the name it shows (else the main name);
//   - an individual with "-<output>" is left out of it (a former girlfriend in the family chart);
//   - an event or note with "<output>" is the one it uses, with "-<output>" one it never uses
//     (of two dates, the doubtful one).
// The outputs are open: a new chart or a report gets a word of its own, and words not known
// (yet) are kept as they are.

/** The fan of the descendants */
const val USE_FAN = "fan"

/** The ancestors (pedigree chart) */
const val USE_ANCESTORS = "ancestors"

/** The family chart */
const val USE_FAMILY = "family"

/** The tree: an individual with "-tree" is not at its top level, but in the group "Left out" */
const val USE_TREE = "tree"

/** The charts, in the order of their tabs */
val USE_CHARTS: List<String> = listOf(USE_FAN, USE_ANCESTORS, USE_FAMILY)

/** The longest word */
private const val MAX_USE_LENGTH = 30

private val USE_WORD = Regex("-?[a-z][a-z0-9_]*")

/** "fan, -family" (as GEDCOM and the column have it) as its words; spaces and case don't matter */
fun parseUseIn(text: String?): List<String> =
    text.orEmpty().split(',', ' ').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

/** The words as stored: "fan, -family"; null without any */
fun formatUseIn(words: List<String>): String? = words.distinct().joinToString(", ").ifEmpty { null }

/** Every word valid: a letter first, then letters, digits or _, with a - before it to leave out; not both */
fun isValidUseIn(words: List<String>): Boolean =
    words.all { it.length <= MAX_USE_LENGTH && USE_WORD.matches(it) } &&
        words.none { !it.startsWith("-") && "-$it" in words }

/** Checked for [output] */
fun List<String>.isUsedIn(output: String): Boolean = output in this

/** Left out of [output] */
fun List<String>.isLeftOutOf(output: String): Boolean = "-$output" in this

/** The words with [output] checked or not; other words stay */
fun List<String>.withUse(output: String, checked: Boolean): List<String> =
    filter { it != output } + listOfNotNull(output.takeIf { checked })

/** The words with [output] left out or not; other words stay */
fun List<String>.withLeftOut(output: String, leftOut: Boolean): List<String> =
    filter { it != "-$output" } + listOfNotNull("-$output".takeIf { leftOut })
