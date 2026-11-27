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
    NOTE_EMPTY("A note needs text"),
    NOTE_TOO_LONG("A note can have at most $MAX_NOTE_LENGTH characters"),
    RELATIVE_NO_NAME("Give a first name or a surname"),
    RELATIVE_FAMILY("Only a child or a partner is added to a chosen family"),
}
