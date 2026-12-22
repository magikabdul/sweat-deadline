package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import java.time.Instant;

/**
 * A Garmin source that stopped working (docs/domain/challenges.md, "Garmin health").
 *
 * @param source       the failing list or the watch check; null when the whole Garmin access needs a new login
 * @param problem      what the owner has to do: log in, wait or have the code fixed
 * @param code         the {@link cloud.cholewa.sweatdeadline.garmin.GarminFailure} of the latest failure; null for
 *                     a login that is needed before any run failed
 * @param lastGoodRead start of the latest run that read the source; null when it never did
 */
public record SourceProblem(GarminSource source, GarminProblem problem, String code, Instant lastGoodRead) {

    /** Whether the problem leaves the stored challenges old; the watch check and the badge lists do not. */
    public boolean affectsLists() {
        return source == null || source.leavesChallengesOld();
    }
}
