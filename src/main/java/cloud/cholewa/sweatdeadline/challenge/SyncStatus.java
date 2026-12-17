package cloud.cholewa.sweatdeadline.challenge;

/**
 * Outcome of a synchronisation.
 */
public enum SyncStatus {
    RUNNING,
    /** Every source was read and stored. */
    OK,
    /** Some sources were read; the others are kept as they were, never as zero. */
    PARTIAL,
    /** Nothing was read. */
    FAILED
}
