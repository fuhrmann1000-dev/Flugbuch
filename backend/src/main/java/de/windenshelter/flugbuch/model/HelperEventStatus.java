package de.windenshelter.flugbuch.model;

/** Life cycle of a helper event (ticket #66). */
public enum HelperEventStatus {
    /** Being prepared, not visible to the public. */
    DRAFT,
    /** Helpers can sign up until the registration deadline. */
    OPEN,
    /** Visible, but no more sign-ups or changes. */
    CLOSED,
    /** Over; personal data is deleted after the retention period. */
    ARCHIVED
}
