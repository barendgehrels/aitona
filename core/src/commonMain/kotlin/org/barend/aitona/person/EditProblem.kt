package org.barend.aitona.person

/**
 * Why an edit cannot be saved. The apps show it in the user's language; the service answers
 * with [english].
 */
enum class EditProblem(val english: String) {
    UNKNOWN_EVENT_KIND("Unknown kind of event"),
    EVENT_NEEDS_TYPE("Say what the event is (description)"),
    EVENT_FIELD_TOO_LONG("A field can have at most $MAX_EVENT_FIELD_LENGTH characters"),
    EVENT_FIELD_ONE_LINE("A field is one line"),
    NO_NAMES("An individual keeps at least one name"),
    NAME_TWICE("A name appears twice"),
    NAME_EMPTY("A name needs a given name or a surname"),
    NAME_SLASH("A name cannot contain a slash (/)"),
    NAME_ONE_LINE("A name is one line"),
    NAME_TOO_LONG("A name part can have at most $MAX_NAME_PART_LENGTH characters"),
    NAME_TYPE_INVALID("A name type is one line of at most $MAX_NAME_TYPE_LENGTH characters"),
    NAME_USE_TWICE("A chart shows one name: check it for one name only"),
    USE_IN_INVALID("Where it is used: words of letters, digits and _, with a - before one to leave it out"),
    REFN_TWICE("A reference appears twice"),
    REFN_EMPTY("A reference needs a value"),
    REFN_INVALID("A reference and its type are one line of at most $MAX_REFN_LENGTH characters"),
    CITATION_NO_SOURCE("A citation needs a source"),
    CITATION_PAGE_INVALID("A page is one line of at most $MAX_CITATION_PAGE_LENGTH characters"),
    CITATION_QUALITY_INVALID("The quality is 0, 1, 2 or 3"),
    NOTE_EMPTY("A note needs text"),
    NOTE_TOO_LONG("A note can have at most $MAX_NOTE_LENGTH characters"),
    RELATIVE_NO_NAME("Give a first name or a surname"),
    RELATIVE_FAMILY("Only a child or a partner is added to a chosen family"),
}
