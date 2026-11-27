package org.barend.aitona.person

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
    /** The size of a new file */
    val byteCount: Long = 0,
    /** Also linked elsewhere: another title shows there too, deleting only unlinks it here */
    val shared: Boolean = false,
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val originalTitle: String? = null,
) {
    val isNew: Boolean get() = id == null

    /** An image (by its name), else another document */
    val isImage: Boolean get() = canHaveDisplay(contentTypeOf(name))

    val problem: UiText? get() = when {
        title.trim().length > MAX_MEDIA_TITLE_LENGTH -> uiText(Res.string.problem_media_title_too_long, MAX_MEDIA_TITLE_LENGTH)
        byteCount > MAX_MEDIA_BYTES -> uiText(Res.string.problem_media_too_large, (MAX_MEDIA_BYTES / (1024 * 1024)).toInt())
        else -> null
    }

    val isChanged: Boolean get() = isNew || title.trim() != originalTitle.orEmpty().trim()

    companion object {
        /** A chosen file, its title proposed from its name */
        fun new(individual: Int, name: String, byteCount: Long) =
            MediaDraft(individual, id = null, name = name, title = proposedMediaTitle(name), byteCount = byteCount)

        fun of(individual: Int, media: PersonMedia): MediaDraft {
            val name = media.file?.substringAfterLast('/')?.substringAfterLast('\\').orEmpty()
            val title = media.title.orEmpty()
            return MediaDraft(individual, media.id, name, title, shared = media.shared, originalTitle = title)
        }
    }
}

/** "2.3 MB", "640 KB" */
fun byteSize(count: Long): String = when {
    count >= 1024 * 1024 -> "${(count * 10 / (1024 * 1024)) / 10.0} MB"
    count >= 1024 -> "${count / 1024} KB"
    else -> "$count bytes"
}
