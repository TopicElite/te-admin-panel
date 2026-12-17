package de.topicelite.admin_panel.enums

/** State of a rating request after a support case. */
enum class SupportRatingStatus {
    /** Thread created, no stars given yet. */
    OPEN,
    /** Stars given; counts in lists and averages. */
    RATED,
    /** The player chose "don't rate". */
    DECLINED,
    /** Deadline passed (or the thread could not be created) without a rating. */
    EXPIRED,
}
