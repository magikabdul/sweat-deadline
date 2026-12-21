package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import java.util.List;
import cloud.cholewa.sweatdeadline.garmin.GarminConnection;

/**
 * State of the Garmin connection and of the synchronisations.
 *
 * @param loginNeeded       the owner has to run tools/garmin-login (again) and hand the tokens over
 * @param running           a synchronisation is running now
 * @param lastRun           the latest synchronisation, whatever its outcome
 * @param lastSuccessfulRun the latest one that read the joined badge challenges
 * @param watchUploadedAt   when the watch last uploaded to Garmin, as known at the latest synchronisation
 * @param backoffUntil      the automatic refresh is paused until then after Garmin failures; null when it runs
 * @param syncBackoffUntil  the automatic synchronisations (the hourly refresh) are paused until then; null when they
 *                          run, even while the watch check is paused
 * @param problems          the Garmin sources that stopped working, empty while everything reads well
 * @param stale             the badge challenges were not read within {@code sweat-deadline.sync.stale-after}
 */
public record SyncState(
    GarminConnection garmin,
    boolean loginNeeded,
    boolean running,
    SyncRunView lastRun,
    SyncRunView lastSuccessfulRun,
    boolean stale,
    List<SourceProblem> problems,
    Instant watchUploadedAt,
    Instant backoffUntil,
    Instant syncBackoffUntil
) {
}
