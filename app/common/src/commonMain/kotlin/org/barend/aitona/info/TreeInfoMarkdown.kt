package org.barend.aitona.info

/** A part of the family's information: "#" is a [Title], "##" a [Subtitle], the rest [Paragraph]s */
sealed interface InfoBlock {
    val text: String

    data class Title(override val text: String) : InfoBlock
    data class Subtitle(override val text: String) : InfoBlock
    data class Paragraph(override val text: String) : InfoBlock
}

/**
 * The blocks of [markdown], in order. Only the parts the family may use: a line starting with
 * "# " is a title, with "## " a subtitle; the other lines are paragraphs, where a blank line ends
 * one and the lines of a paragraph are joined by spaces. Everything else (lists, bold, links,
 * HTML) is shown as written.
 */
fun parseTreeInfo(markdown: String): List<InfoBlock> {
    val blocks = mutableListOf<InfoBlock>()
    val lines = mutableListOf<String>()
    fun endParagraph() {
        if (lines.isNotEmpty()) {
            blocks += InfoBlock.Paragraph(lines.joinToString(" "))
            lines.clear()
        }
    }
    for (raw in markdown.lines()) {
        val line = raw.trim()
        when {
            line.isEmpty() -> endParagraph()
            line.startsWith("## ") -> {
                endParagraph()
                blocks += InfoBlock.Subtitle(line.removePrefix("## ").trim())
            }
            line.startsWith("# ") -> {
                endParagraph()
                blocks += InfoBlock.Title(line.removePrefix("# ").trim())
            }
            else -> lines += line
        }
    }
    endParagraph()
    return blocks
}
