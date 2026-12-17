package cloud.cholewa.sweatdeadline.challenge;

/**
 * Where the final value of an ended challenge came from.
 */
public enum FinalSource {
    /** The list of ended challenges ({@code badgeChallenge/completed}). */
    COMPLETED,
    /** The single-challenge endpoint, when the list did not have it. */
    DETAIL,
    /** Neither had it: the last value read while it ran is kept. */
    LAST_SNAPSHOT
}
