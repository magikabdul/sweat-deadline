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

    /** Whether the source is a list (not the watch check), so that its failure is a health problem of its own. */
    public boolean isList() {
        return this != WATCH;
    }

    /** Whether a failure leaves the stored challenges old: neither the watch check nor the badge lists do. */
    public boolean leavesChallengesOld() {
        return this != WATCH && this != BADGE_PROGRESS;
    }
}
