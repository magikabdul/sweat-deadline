package cloud.cholewa.sweatdeadline.challenge;

/**
 * Lifecycle of a joined challenge as the application saw it. Upcoming and running are derived from the dates.
 */
public enum ChallengeState {
    /** In a joined list at the last successful read: upcoming or running. */
    ACTIVE,
    /** Ended; its final value was taken (see {@link FinalSource}). */
    ENDED,
    /** Gone from the joined list before its end, and not among the ended ones: left by the owner. */
    LEFT
}
