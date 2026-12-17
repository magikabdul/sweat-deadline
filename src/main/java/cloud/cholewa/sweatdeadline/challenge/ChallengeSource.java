package cloud.cholewa.sweatdeadline.challenge;

/**
 * Which Garmin list a challenge comes from.
 */
public enum ChallengeSource {
    /** Garmin badge challenge with dates ({@code badgeChallenge/non-completed}). */
    BADGE,
    /** Virtual (expedition) challenge without dates ({@code virtualChallenge/inProgress}). */
    VIRTUAL,
    /** The weekly ad-hoc step challenge with friends ({@code challenge-service/challenge/active}). */
    AD_HOC
}
