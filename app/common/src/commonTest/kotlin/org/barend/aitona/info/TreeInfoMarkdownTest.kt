package org.barend.aitona.info

import kotlin.test.Test
import kotlin.test.assertEquals

class TreeInfoMarkdownTest {
    @Test
    fun titlesSubtitlesAndParagraphs() {
        val blocks = parseTreeInfo("# John Johnson family\n\n## Origin\n\nThe first line.\n\nA second paragraph.")
        assertEquals(
            listOf(
                InfoBlock.Title("John Johnson family"),
                InfoBlock.Subtitle("Origin"),
                InfoBlock.Paragraph("The first line."),
                InfoBlock.Paragraph("A second paragraph."),
            ),
            blocks,
        )
    }

    @Test
    fun linesOfAParagraphAreJoined() {
        assertEquals(listOf(InfoBlock.Paragraph("One line and another.")), parseTreeInfo("One line\nand another.\n"))
    }

    @Test
    fun aHeadingEndsAParagraph() {
        assertEquals(
            listOf(InfoBlock.Paragraph("Before"), InfoBlock.Title("After"), InfoBlock.Paragraph("Text")),
            parseTreeInfo("Before\n# After\nText"),
        )
    }

    @Test
    fun otherMarkupIsShownAsWritten() {
        assertEquals(
            listOf(InfoBlock.Paragraph("### Not a subtitle"), InfoBlock.Paragraph("* **bold** item"), InfoBlock.Paragraph("#Title")),
            parseTreeInfo("### Not a subtitle\n\n* **bold** item\n\n#Title"),
        )
    }

    @Test
    fun windowsLineEndsAndEmptyTextGiveNothingOrTheTrimmedText() {
        assertEquals(listOf(InfoBlock.Title("Title"), InfoBlock.Paragraph("Text")), parseTreeInfo("# Title\r\n\r\nText\r\n"))
        assertEquals(emptyList(), parseTreeInfo("  \n\n"))
    }
}
