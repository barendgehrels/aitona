package org.barend.aitona.person

import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.problem_media_title_too_long
import org.barend.aitona.resources.problem_media_too_large

/**
 * One media file of the individual while it is edited: a new file to upload (its bytes stay in the
 * view model), or another title for one of theirs. Saved, or deleted, on its own.
 */
data class MediaDraft(
    /** The individual whose details are shown */
    val individual: Int,
    /** The multimedia object; null for a new file */
    val id: Int?,
    /** The file's name, as chosen or as stored */
    val name: String,
    val title: String = "",
    /** The date of the image, as GEDCOM writes it (_DATE, not standard GEDCOM); empty for none */
    val date: String = "",
    /** The size of a new file */
    val byteCount: Long = 0,
    /** Also linked elsewhere: another title shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val originalTitle: String? = null,
    private val originalDate: String? = null,
) {
    val isNew: Boolean get() = id == null

    /** The date to save: normalized, null for none */
    val dateOrNull: String? get() = storedDate(date)

    /** Empty, or a date that GEDCOM understands (or a phrase in brackets) */
    val isDateValid: Boolean get() = isValidDate(date)

    /** An image (by its name), else another document */
    val isImage: Boolean get() = canHaveDisplay(contentTypeOf(name))

    val problem: UiText? get() = when {
        title.trim().length > MAX_MEDIA_TITLE_LENGTH -> uiText(Res.string.problem_media_title_too_long, MAX_MEDIA_TITLE_LENGTH)
        byteCount > ServiceSettings.maxMediaBytes -> uiText(Res.string.problem_media_too_large, ServiceSettings.maxMediaBytes)
        else -> null
    }

    val isChanged: Boolean
        get() = isNew || title.trim() != originalTitle.orEmpty().trim() || dateOrNull != storedDate(originalDate.orEmpty())

    companion object {
        /** A chosen file, its title proposed from its name */
        fun new(individual: Int, name: String, byteCount: Long) =
            MediaDraft(individual, id = null, name = name, title = proposedMediaTitle(name), byteCount = byteCount)

        /** A date as it is stored: normalized, null for none */
        private fun storedDate(date: String): String? = normalizedDate(date.trim()).ifEmpty { null }

        fun of(individual: Int, media: PersonMedia): MediaDraft {
            val name = media.file?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()
            val title = media.title.orEmpty()
            val date = media.date.orEmpty()
            return MediaDraft(individual, media.id, name, title, date, shared = media.shared, originalTitle = title, originalDate = date)
        }
    }
}

/** "2.3 MB", "640 KB" */
fun byteSize(count: Long): String = when {
    count >= 1024 * 1024 -> "${(count * 10 / (1024 * 1024)) / 10.0} MB"
    count >= 1024 -> "${count / 1024} KB"
    else -> "$count bytes"
}
