package cloud.cholewa.sweatdeadline.challenge;

/**
 * A Garmin list the application reads, as the Garmin health warning names it.
 */
public enum GarminSource {
    /** {@code badgeChallenge/non-completed}. */
    BADGE,
    /** {@code virtualChallenge/inProgress}. */
    VIRTUAL,
    /** {@code challenge-service/challenge/active}, the weekly step challenge. */
    AD_HOC,
    /** {@code badgeChallenge/available}, the badge challenges the owner has not joined. */
    AVAILABLE
}
