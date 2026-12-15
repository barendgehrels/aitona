package org.barend.aitona.person

import org.barend.aitona.gedcom.gedcomDateToSortDate
import org.barend.aitona.gedcom.parseGedcomDate

/**
 * The media in the order of the gallery: by date, as the events are, the media without a date
 * after them, by title. The date sorts on its sort date, so "ABT 1900" comes with 1900.
 */
internal fun List<PersonMedia>.sortedForGallery(): List<PersonMedia> {
    fun sortDate(item: PersonMedia): String? =
        item.date?.takeIf { it.isNotBlank() }?.let { gedcomDateToSortDate(parseGedcomDate(it)).first }?.ifEmpty { null }
    return sortedWith(compareBy<PersonMedia>({ sortDate(it) == null }, { sortDate(it) }, { mediaTitle(it).lowercase() }))
}
