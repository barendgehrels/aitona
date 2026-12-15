package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/**
 * One event while it is edited: a new one, or a change of one of the individual's (or of one of
 * their families). Saved, or deleted, on its own.
 */
data class EventDraft(
    /** The individual whose details are shown */
    val individual: Int,
    /** Null for a new event */
    val id: Int?,
    /** A family event: its family; null for an event of the individual */
    val family: Int?,
    val code: String,
    val attribute: String = "",
    val type: String = "",
    val date: String = "",
    val place: String = "",
    val age: String = "",
    val cause: String = "",
    /** Of a family event: the ages of husband and wife at it */
    val husbandAge: String = "",
    val wifeAge: String = "",
    /** Known to be wrong: kept, but not used for the tree and the charts */
    val wrong: Boolean = false,
    /** As stored: the edit has [wrong] only when it differs */
    private val storedWrong: Boolean = false,
    /** The sources cited for the stored event: they go when it is deleted */
    val citations: Int = 0,
    /** Delete was pressed once: the editor asks to confirm */
    val confirmingDelete: Boolean = false,
    private val original: EventEdit? = null,
) {
    val isNew: Boolean get() = id == null

    /** The kinds of event that can be chosen: those of a family, or those of an individual */
    val codes: List<String> get() = if (family != null) FAMILY_EVENT_CODES else INDIVIDUAL_EVENT_CODES

    val edit: EventEdit
        get() = EventEdit(
            id, family, code, attribute, type, date, place, age, cause,
            husbandAge = if (family != null) husbandAge else "", wifeAge = if (family != null) wifeAge else "",
            wrong = wrong.takeIf { it != storedWrong },
        )

    /** Null when the event can be saved (the service still checks the date and the age) */
    val problem: UiText? get() = eventProblem(edit, isFamilyEvent = family != null)?.text()

    val isChanged: Boolean get() = original == null || edit.trimmed() != original.trimmed()

    /** Whether the editor shows a value field (OCCU organist) */
    val hasValue: Boolean get() = code in ATTRIBUTE_CODES && !needsType(code)

    /** A new event for the individual (null) or for one of their families; the kind stays if it fits */
    fun forFamily(family: Int?): EventDraft {
        val next = copy(family = family)
        return if (code in next.codes) next else next.copy(code = next.codes.first())
    }

    /** The picker shows the kinds of the individual: of their own event, or of a new one */
    val canBeOfIndividual: Boolean get() = family == null || isNew

    /** The picker shows the kinds of a family: of a family event, or of a new one when there are [families] */
    fun canBeOfFamily(families: List<Int>): Boolean = family != null || (isNew && families.isNotEmpty())

    /**
     * The kind chosen in the picker. A new event goes to the individual, or ([ofFamily]) to its
     * family, else to the first of [families]; a stored one stays where it is. A type of one's own
     * ([type]) comes with it.
     */
    fun withKind(code: String, ofFamily: Boolean, families: List<Int>, type: String? = null): EventDraft {
        val owner = when {
            !isNew -> family
            ofFamily -> family ?: families.firstOrNull()
            else -> null
        }
        return copy(family = owner, code = code, type = type ?: this.type)
    }

    companion object {
        fun new(individual: Int) = EventDraft(individual, id = null, family = null, code = "BIRT")

        fun of(individual: Int, event: PersonEvent): EventDraft {
            val draft = EventDraft(
                individual, event.id, event.family, event.code.orEmpty(),
                attribute = event.attribute.orEmpty(), type = event.type.orEmpty(), date = event.date.orEmpty(),
                place = event.place.orEmpty(), age = event.age.orEmpty(), cause = event.cause.orEmpty(),
                husbandAge = event.husbandAge.orEmpty(), wifeAge = event.wifeAge.orEmpty(),
                wrong = event.wrong, storedWrong = event.wrong,
                citations = event.citations,
            )
            return draft.copy(original = draft.edit)
        }
    }
}

private fun EventEdit.trimmed() = copy(
    attribute = attribute.trim(), type = type.trim(), date = date.trim(), place = place.trim(), age = age.trim(), cause = cause.trim(),
    husbandAge = husbandAge.trim(), wifeAge = wifeAge.trim(),
)
