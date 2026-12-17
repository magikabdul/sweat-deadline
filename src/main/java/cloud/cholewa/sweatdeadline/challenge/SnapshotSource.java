package cloud.cholewa.sweatdeadline.challenge;

/**
 * Which Garmin read a snapshot comes from.
 */
public enum SnapshotSource {
    /** A joined list (running challenges). */
    LIST,
    /** The list of ended challenges: the final value. */
    COMPLETED,
    /** The single-challenge endpoint: the final value. */
    DETAIL
}
