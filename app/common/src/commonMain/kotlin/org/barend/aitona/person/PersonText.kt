package org.barend.aitona.person

import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import org.barend.aitona.tree.FamilyPartners
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.name_type_aka
import org.barend.aitona.resources.name_type_birth
import org.barend.aitona.resources.name_type_immigrant
import org.barend.aitona.resources.name_type_maiden
import org.barend.aitona.resources.name_type_married
import org.barend.aitona.resources.problem_name_type_invalid
import org.barend.aitona.resources.problem_name_use_twice
import org.barend.aitona.resources.problem_use_in_invalid
import org.barend.aitona.resources.problem_refn_empty
import org.barend.aitona.resources.problem_citation_field_invalid
import org.barend.aitona.resources.problem_source_no_title
import org.barend.aitona.resources.problem_source_line_invalid
import org.barend.aitona.resources.problem_source_text_too_long
import org.barend.aitona.resources.problem_source_event_empty
import org.barend.aitona.resources.problem_source_no_repository
import org.barend.aitona.resources.problem_source_row_twice
import org.barend.aitona.resources.problem_source_cited
import org.barend.aitona.resources.problem_repository_no_name
import org.barend.aitona.resources.problem_repository_used
import org.barend.aitona.resources.problem_sex_invalid
import org.barend.aitona.resources.problem_xref_invalid
import org.barend.aitona.resources.problem_xref_taken
import org.barend.aitona.resources.problem_record_number_invalid
import org.barend.aitona.resources.problem_restriction_invalid
import org.barend.aitona.resources.problem_refn_invalid
import org.barend.aitona.resources.problem_refn_twice
import org.barend.aitona.resources.problem_citation_no_source
import org.barend.aitona.resources.problem_citation_page_invalid
import org.barend.aitona.resources.problem_citation_quality_invalid
import org.barend.aitona.resources.citation_line
import org.barend.aitona.resources.event_adop
import org.barend.aitona.resources.event_age
import org.barend.aitona.resources.event_husband_age
import org.barend.aitona.resources.event_wife_age
import org.barend.aitona.resources.event_anul
import org.barend.aitona.resources.event_bapm
import org.barend.aitona.resources.event_barm
import org.barend.aitona.resources.event_basm
import org.barend.aitona.resources.event_birt
import org.barend.aitona.resources.event_bles
import org.barend.aitona.resources.event_buri
import org.barend.aitona.resources.event_cast
import org.barend.aitona.resources.event_cause
import org.barend.aitona.resources.event_cens
import org.barend.aitona.resources.event_chr
import org.barend.aitona.resources.event_chra
import org.barend.aitona.resources.event_conf
import org.barend.aitona.resources.event_crem
import org.barend.aitona.resources.event_deat
import org.barend.aitona.resources.event_div
import org.barend.aitona.resources.event_divf
import org.barend.aitona.resources.event_dscr
import org.barend.aitona.resources.event_educ
import org.barend.aitona.resources.event_emig
import org.barend.aitona.resources.event_enga
import org.barend.aitona.resources.event_even
import org.barend.aitona.resources.event_fact
import org.barend.aitona.resources.event_fcom
import org.barend.aitona.resources.event_grad
import org.barend.aitona.resources.event_idno
import org.barend.aitona.resources.event_immi
import org.barend.aitona.resources.event_marb
import org.barend.aitona.resources.event_marc
import org.barend.aitona.resources.event_marl
import org.barend.aitona.resources.event_marr
import org.barend.aitona.resources.event_mars
import org.barend.aitona.resources.event_nati
import org.barend.aitona.resources.event_natu
import org.barend.aitona.resources.event_nchi
import org.barend.aitona.resources.event_nmr
import org.barend.aitona.resources.event_occu
import org.barend.aitona.resources.event_ordn
import org.barend.aitona.resources.event_prob
import org.barend.aitona.resources.event_prop
import org.barend.aitona.resources.event_reli
import org.barend.aitona.resources.event_resi
import org.barend.aitona.resources.event_reti
import org.barend.aitona.resources.event_ssn
import org.barend.aitona.resources.event_titl
import org.barend.aitona.resources.event_will
import org.barend.aitona.resources.event_with
import org.barend.aitona.resources.name_aka
import org.barend.aitona.resources.name_birn
import org.barend.aitona.resources.name_marnm
import org.barend.aitona.resources.name_name
import org.barend.aitona.resources.problem_event_field_one_line
import org.barend.aitona.resources.problem_date_invalid
import org.barend.aitona.resources.problem_age_invalid
import org.barend.aitona.resources.problem_partner_age_not_family
import org.barend.aitona.resources.problem_event_field_too_long
import org.barend.aitona.resources.problem_event_needs_type
import org.barend.aitona.resources.problem_name_empty
import org.barend.aitona.resources.problem_name_one_line
import org.barend.aitona.resources.problem_name_slash
import org.barend.aitona.resources.problem_name_too_long
import org.barend.aitona.resources.problem_name_twice
import org.barend.aitona.resources.problem_no_names
import org.barend.aitona.resources.problem_note_empty
import org.barend.aitona.resources.problem_note_too_long
import org.barend.aitona.resources.problem_relative_family
import org.barend.aitona.resources.problem_relative_no_name
import org.barend.aitona.resources.event_registered_partnership
import org.barend.aitona.resources.problem_unknown_event_kind
import org.jetbrains.compose.resources.StringResource
import org.barend.aitona.foundation.displayedDate

/** The GEDCOM 5.5.5 individual and family events and attributes, in words */
private val EVENT_LABELS: Map<String, StringResource> = mapOf(
    "BIRT" to Res.string.event_birt,
    "CHR" to Res.string.event_chr,
    "BAPM" to Res.string.event_bapm,
    "DEAT" to Res.string.event_deat,
    "BURI" to Res.string.event_buri,
    "CREM" to Res.string.event_crem,
    "ADOP" to Res.string.event_adop,
    "BARM" to Res.string.event_barm,
    "BASM" to Res.string.event_basm,
    "BLES" to Res.string.event_bles,
    "CHRA" to Res.string.event_chra,
    "CONF" to Res.string.event_conf,
    "FCOM" to Res.string.event_fcom,
    "ORDN" to Res.string.event_ordn,
    "NATU" to Res.string.event_natu,
    "EMIG" to Res.string.event_emig,
    "IMMI" to Res.string.event_immi,
    "CENS" to Res.string.event_cens,
    "PROB" to Res.string.event_prob,
    "WILL" to Res.string.event_will,
    "GRAD" to Res.string.event_grad,
    "RETI" to Res.string.event_reti,
    "RESI" to Res.string.event_resi,
    "OCCU" to Res.string.event_occu,
    "EDUC" to Res.string.event_educ,
    "RELI" to Res.string.event_reli,
    "TITL" to Res.string.event_titl,
    "NATI" to Res.string.event_nati,
    "CAST" to Res.string.event_cast,
    "DSCR" to Res.string.event_dscr,
    "PROP" to Res.string.event_prop,
    "SSN" to Res.string.event_ssn,
    "IDNO" to Res.string.event_idno,
    "NCHI" to Res.string.event_nchi,
    "NMR" to Res.string.event_nmr,
    "MARR" to Res.string.event_marr,
    "MARB" to Res.string.event_marb,
    "MARC" to Res.string.event_marc,
    "MARL" to Res.string.event_marl,
    "MARS" to Res.string.event_mars,
    "ENGA" to Res.string.event_enga,
    "DIV" to Res.string.event_div,
    "DIVF" to Res.string.event_divf,
    "ANUL" to Res.string.event_anul,
    "EVEN" to Res.string.event_even,
    "FACT" to Res.string.event_fact,
)

private val NAME_LABELS: Map<String, StringResource> = mapOf(
    "NAME" to Res.string.name_name,
    "_AKA" to Res.string.name_aka,
    "_MARNM" to Res.string.name_marnm,
    "_BIRN" to Res.string.name_birn,
)

private val NAME_TYPE_LABELS: Map<String, StringResource> = mapOf(
    "birth" to Res.string.name_type_birth,
    "aka" to Res.string.name_type_aka,
    "immigrant" to Res.string.name_type_immigrant,
    "maiden" to Res.string.name_type_maiden,
    "married" to Res.string.name_type_married,
)

/** A name type (NAME.TYPE) in words: a standard one translated (any case), else as written */
fun nameTypeLabel(type: String): UiText =
    NAME_TYPE_LABELS[type.trim().lowercase()]?.let { uiText(it) } ?: UiText.Plain(type.trim())

private fun String?.orNullIfBlank(): String? = this?.takeIf { it.isNotBlank() }

/** "Birth", "Occupation": a kind of event in words */
fun eventLabel(code: String): UiText = EVENT_LABELS[code]?.let { uiText(it) } ?: UiText.Plain(code)

/** "Birth", "Occupation"; an EVEN or FACT by its TYPE ("Event: graduation" would say less than "Graduation") */
fun eventTitle(event: PersonEvent): UiText {
    val code = event.code.orEmpty()
    val type = event.type.orNullIfBlank()
    if ((code == "EVEN" || code == "FACT") && type != null) return UiText.Plain(type)
    if (isRegisteredPartnership(code, type)) return uiText(Res.string.event_registered_partnership)
    return EVENT_LABELS[code]?.let { uiText(it) } ?: UiText.Plain(code.ifEmpty { "?" })
}

/** Date and place: "2 Oct 1822, Weston" */
fun eventWhenAndWhere(event: PersonEvent): String =
    listOfNotNull(event.date.orNullIfBlank()?.let(::displayedDate), event.place.orNullIfBlank()).joinToString(", ")

/**
 * The rest of an event, one line each: the value of an attribute, the type (if not the title),
 * the partner of a family event, the ages, cause, and the notes.
 */
fun eventDetails(event: PersonEvent, partner: String?, partners: FamilyPartners? = null): List<UiText> = buildList {
    event.attribute.orNullIfBlank()?.let { add(UiText.Plain(it)) }
    val code = event.code.orEmpty()
    if (code != "EVEN" && code != "FACT" && !isRegisteredPartnership(code, event.type)) event.type.orNullIfBlank()?.let { add(UiText.Plain(it)) }
    partner?.let { add(uiText(Res.string.event_with, it)) }
    event.age.orNullIfBlank()?.let { add(uiText(Res.string.event_age, it)) }
    event.husbandAge.orNullIfBlank()?.let {
        add(uiText(if (isHusbandAge(true, partners?.husband?.sex)) Res.string.event_husband_age else Res.string.event_wife_age, it))
    }
    event.wifeAge.orNullIfBlank()?.let {
        add(uiText(if (isHusbandAge(false, partners?.wife?.sex)) Res.string.event_husband_age else Res.string.event_wife_age, it))
    }
    event.cause.orNullIfBlank()?.let { add(uiText(Res.string.event_cause, it)) }
    event.notes.mapNotNullTo(this) { it.text.orNullIfBlank()?.let(UiText::Plain) }
    event.cited.mapTo(this) { uiText(Res.string.citation_line, citationText(it)) }
}

/** "Married name", or the tag itself */
fun nameLabel(name: PersonName): UiText {
    val code = name.code.orEmpty()
    return NAME_LABELS[code.ifEmpty { "NAME" }]?.let { uiText(it) } ?: UiText.Plain(code)
}

/** Why an edit cannot be saved, in the user's language */
fun EditProblem.text(): UiText = when (this) {
    EditProblem.UNKNOWN_EVENT_KIND -> uiText(Res.string.problem_unknown_event_kind)
    EditProblem.EVENT_NEEDS_TYPE -> uiText(Res.string.problem_event_needs_type)
    EditProblem.EVENT_FIELD_TOO_LONG -> uiText(Res.string.problem_event_field_too_long, MAX_EVENT_FIELD_LENGTH)
    EditProblem.EVENT_FIELD_ONE_LINE -> uiText(Res.string.problem_event_field_one_line)
    EditProblem.DATE_INVALID -> uiText(Res.string.problem_date_invalid)
    EditProblem.AGE_INVALID -> uiText(Res.string.problem_age_invalid)
    EditProblem.PARTNER_AGE_NOT_FAMILY -> uiText(Res.string.problem_partner_age_not_family)
    EditProblem.NO_NAMES -> uiText(Res.string.problem_no_names)
    EditProblem.NAME_TWICE -> uiText(Res.string.problem_name_twice)
    EditProblem.NAME_EMPTY -> uiText(Res.string.problem_name_empty)
    EditProblem.NAME_SLASH -> uiText(Res.string.problem_name_slash)
    EditProblem.NAME_ONE_LINE -> uiText(Res.string.problem_name_one_line)
    EditProblem.NAME_TOO_LONG -> uiText(Res.string.problem_name_too_long, MAX_NAME_PART_LENGTH)
    EditProblem.NAME_TYPE_INVALID -> uiText(Res.string.problem_name_type_invalid, MAX_NAME_TYPE_LENGTH)
    EditProblem.NAME_USE_TWICE -> uiText(Res.string.problem_name_use_twice)
    EditProblem.USE_IN_INVALID -> uiText(Res.string.problem_use_in_invalid)
    EditProblem.REFN_TWICE -> uiText(Res.string.problem_refn_twice)
    EditProblem.REFN_EMPTY -> uiText(Res.string.problem_refn_empty)
    EditProblem.REFN_INVALID -> uiText(Res.string.problem_refn_invalid, MAX_REFN_LENGTH)
    EditProblem.SEX_INVALID -> uiText(Res.string.problem_sex_invalid)
    EditProblem.XREF_INVALID -> uiText(Res.string.problem_xref_invalid, MAX_XREF_LENGTH)
    EditProblem.XREF_TAKEN -> uiText(Res.string.problem_xref_taken)
    EditProblem.RECORD_NUMBER_INVALID -> uiText(Res.string.problem_record_number_invalid, MAX_REFN_LENGTH)
    EditProblem.RESTRICTION_INVALID -> uiText(Res.string.problem_restriction_invalid)
    EditProblem.CITATION_NO_SOURCE -> uiText(Res.string.problem_citation_no_source)
    EditProblem.CITATION_PAGE_INVALID -> uiText(Res.string.problem_citation_page_invalid, MAX_CITATION_PAGE_LENGTH)
    EditProblem.CITATION_QUALITY_INVALID -> uiText(Res.string.problem_citation_quality_invalid)
    EditProblem.CITATION_FIELD_INVALID -> uiText(Res.string.problem_citation_field_invalid, MAX_SOURCE_LINE_LENGTH)
    EditProblem.SOURCE_NO_TITLE -> uiText(Res.string.problem_source_no_title)
    EditProblem.SOURCE_LINE_INVALID -> uiText(Res.string.problem_source_line_invalid, MAX_SOURCE_LINE_LENGTH)
    EditProblem.SOURCE_TEXT_TOO_LONG -> uiText(Res.string.problem_source_text_too_long, MAX_SOURCE_TEXT_LENGTH)
    EditProblem.SOURCE_EVENT_EMPTY -> uiText(Res.string.problem_source_event_empty)
    EditProblem.SOURCE_NO_REPOSITORY -> uiText(Res.string.problem_source_no_repository)
    EditProblem.SOURCE_ROW_TWICE -> uiText(Res.string.problem_source_row_twice)
    EditProblem.SOURCE_CITED -> uiText(Res.string.problem_source_cited)
    EditProblem.REPOSITORY_NO_NAME -> uiText(Res.string.problem_repository_no_name)
    EditProblem.REPOSITORY_USED -> uiText(Res.string.problem_repository_used)
    EditProblem.NOTE_EMPTY -> uiText(Res.string.problem_note_empty)
    EditProblem.NOTE_TOO_LONG -> uiText(Res.string.problem_note_too_long, MAX_NOTE_LENGTH)
    EditProblem.RELATIVE_NO_NAME -> uiText(Res.string.problem_relative_no_name)
    EditProblem.RELATIVE_FAMILY -> uiText(Res.string.problem_relative_family)
}

/** The whole name, with prefix, suffix and nickname: "Dr. Johann Sebastian Bach Jr. \"Sebastian\"" */
fun fullName(name: PersonName): String {
    val main = listOfNotNull(name.prefix.orNullIfBlank(), name.name.orNullIfBlank() ?: "?", name.suffix.orNullIfBlank())
        .joinToString(" ").let(::displayName)
    val nickname = name.nickname.orNullIfBlank()?.let(::displayName)
    return if (nickname != null) "$main \"$nickname\"" else main
}

/** The ids of an individual: "Id 12 · @I12@ · RIN 7 · REFN 3a (user)" */
fun idLine(person: PersonResponse): String = buildList {
    add("Id ${person.id}")
    person.xrefId.orNullIfBlank()?.let { add(it) }
    person.rin.orNullIfBlank()?.let { add("RIN $it") }
    person.rfn.orNullIfBlank()?.let { add("RFN $it") }
    person.afn.orNullIfBlank()?.let { add("AFN $it") }
    person.resn.orNullIfBlank()?.let { add("RESN $it") }
    for (refn in person.refns) {
        val value = refn.value.orNullIfBlank() ?: continue
        add(refn.type.orNullIfBlank()?.let { "REFN $value ($it)" } ?: "REFN $value")
    }
}.joinToString(" · ")
