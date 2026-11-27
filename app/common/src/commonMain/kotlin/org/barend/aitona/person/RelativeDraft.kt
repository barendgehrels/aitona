package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.relative_father
import org.barend.aitona.resources.relative_mother
import org.barend.aitona.resources.relative_spouse
import org.barend.aitona.resources.relative_child
import org.barend.aitona.resources.relative_sibling
import org.barend.aitona.resources.relative_new_father
import org.barend.aitona.resources.relative_new_mother
import org.barend.aitona.resources.relative_new_spouse
import org.barend.aitona.resources.relative_new_child
import org.barend.aitona.resources.relative_new_sibling
import org.barend.aitona.resources.sex_male
import org.barend.aitona.resources.sex_female
import org.barend.aitona.resources.sex_unknown
import org.jetbrains.compose.resources.StringResource
import org.barend.aitona.foundation.UiText

/** A new relative of the shown individual while it is entered, before it is added */
data class RelativeDraft(
    /** The individual whose details are shown */
    val individual: Int,
    val kind: RelativeKind,
    /** For a child or a partner: the family (null for a new one) */
    val family: Int? = null,
    val given: String = "",
    val surname: String = "",
    val sex: String = "U",
    val birthDate: String = "",
    val birthPlace: String = "",
    val deathDate: String = "",
    val deathPlace: String = "",
) {
    val request: AddRelativeRequest
        get() = AddRelativeRequest(
            individual, kind, family.takeIf { kind.choosesFamily },
            given.trim(), surname.trim(), relativeSex(kind, sex),
            birthDate.trim(), birthPlace.trim(), deathDate.trim(), deathPlace.trim(),
        )

    /** Null when it can be added (the service still checks the dates) */
    val problem: UiText? get() = relativeProblem(request)?.text()

    /** A father or mother has the sex of the kind */
    val hasSexChoice: Boolean get() = kind != RelativeKind.FATHER && kind != RelativeKind.MOTHER
}

/** "Father", "Brother or sister": what the new relative is, in words */
fun relativeLabel(kind: RelativeKind): StringResource = when (kind) {
    RelativeKind.FATHER -> Res.string.relative_father
    RelativeKind.MOTHER -> Res.string.relative_mother
    RelativeKind.PARTNER -> Res.string.relative_spouse
    RelativeKind.CHILD -> Res.string.relative_child
    RelativeKind.SIBLING -> Res.string.relative_sibling
}

/** "New father of %1$s": the title of the editor */
fun relativeTitle(kind: RelativeKind): StringResource = when (kind) {
    RelativeKind.FATHER -> Res.string.relative_new_father
    RelativeKind.MOTHER -> Res.string.relative_new_mother
    RelativeKind.PARTNER -> Res.string.relative_new_spouse
    RelativeKind.CHILD -> Res.string.relative_new_child
    RelativeKind.SIBLING -> Res.string.relative_new_sibling
}

fun sexLabel(sex: String): StringResource = when (sex) {
    "M" -> Res.string.sex_male
    "F" -> Res.string.sex_female
    else -> Res.string.sex_unknown
}
