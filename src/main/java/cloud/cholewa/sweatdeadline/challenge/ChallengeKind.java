package cloud.cholewa.sweatdeadline.challenge;

/**
 * How progress is counted, from Garmin's {@code badgeTypeIds}.
 */
public enum ChallengeKind {
    /** Progress towards a total ({@code badgeTypeIds} contains 4). */
    CUMULATIVE,
    /** One qualifying activity; no progress, only the earned date. */
    ONE_TIME
}
