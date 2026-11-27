package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.delete_with
import org.barend.aitona.resources.delete_family_goes
import org.barend.aitona.resources.delete_family_stays
import org.barend.aitona.resources.count_names
import org.barend.aitona.resources.count_events
import org.barend.aitona.resources.count_media
import org.barend.aitona.resources.count_sources_cited
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import org.barend.aitona.tree.DeleteConfirmation
import kotlin.test.Test
import kotlin.test.assertEquals

class DeleteLinesTest {
    @Test
    fun inSentences() {
        val preview = DeleteIndividualResponse(5, deleted = false, names = 1, events = 2, media = 1, citations = 1)
        val ken = UiText.Plain("Ken Fisher")
        val johnPeter = UiText.Plain("John, Peter")
        assertEquals(
            listOf(
                uiText(Res.string.delete_with, UiText.Joined(listOf(
                    UiText.Plural(Res.plurals.count_names, 1), UiText.Plural(Res.plurals.count_events, 2),
                    UiText.Plural(Res.plurals.count_media, 1), UiText.Plural(Res.plurals.count_sources_cited, 1),
                ))),
                uiText(Res.string.delete_family_goes, ken),
                uiText(Res.string.delete_family_stays, johnPeter),
            ),
            deleteLines(DeleteConfirmation("Kate Wood", preview, listOf(ken), listOf(johnPeter))),
        )
        assertEquals(emptyList(), deleteLines(DeleteConfirmation("X", DeleteIndividualResponse(6, deleted = false), emptyList(), emptyList())))
    }
}
