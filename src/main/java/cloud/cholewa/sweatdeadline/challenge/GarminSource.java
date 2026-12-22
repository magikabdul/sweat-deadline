package cloud.cholewa.sweatdeadline.challenge;

/**
 * A Garmin source the application reads, as the Garmin health warning names it: the four lists and the watch check.
 */
public enum GarminSource {
    /** {@code badgeChallenge/non-completed}. */
    BADGE,
    /** {@code virtualChallenge/inProgress}. */
    VIRTUAL,
    /** {@code challenge-service/challenge/active}, the weekly step challenge. */
    AD_HOC,
    /** {@code badgeChallenge/available}, the badge challenges the owner has not joined. */
    AVAILABLE,
    /** {@code badge-service} lists, the badges with a target the owner may follow (streaks and others). */
    BADGE_PROGRESS,
    /** The light watch check ({@code mylastused}), not a list: nothing is stored from it but the upload time. */
    WATCH;

    /** Whether the source is a list of challenges, whose failure leaves the stored data old. */
    public boolean isList() {
        return this != WATCH;
    }
}
