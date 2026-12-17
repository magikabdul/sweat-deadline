package cloud.cholewa.sweatdeadline.challenge;

/**
 * Where a challenge stands against its deadline.
 */
public enum PaceStatus {
    /** Goal reached. */
    DONE,
    /** At least as far as an even pace from the start would be by the start of today. */
    ON_TRACK,
    /** Behind an even pace. */
    BEHIND,
    /** Ended without reaching the goal. */
    MISSED,
    /** Not started yet. */
    UPCOMING,
    /** No measurable goal or no end date (one-time and virtual challenges). */
    NOT_APPLICABLE
}
