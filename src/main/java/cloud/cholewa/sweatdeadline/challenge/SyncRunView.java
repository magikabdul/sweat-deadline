package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;

/**
 * One synchronisation as the API shows it.
 */
public record SyncRunView(
    long id,
    SyncTrigger trigger,
    Instant startedAt,
    Instant finishedAt,
    SyncStatus status,
    SourceStatus badgeStatus,
    SourceStatus virtualStatus,
    SourceStatus adHocStatus,
    SourceStatus availableStatus,
    SourceStatus badgeProgressStatus,
    String errorCode,
    String error,
    Integer challenges,
    Integer snapshots,
    Instant watchUploadedAt,
    Integer changed
) {

    public static SyncRunView of(SyncRun run) {
        return new SyncRunView(run.getId(), run.getTrigger(), run.getStartedAt(), run.getFinishedAt(), run.getStatus(),
            run.getBadgeStatus(), run.getVirtualStatus(), run.getAdHocStatus(), run.getAvailableStatus(), run.getBadgeProgressStatus(), run.getErrorCode(), run.getError(), run.getChallenges(),
            run.getSnapshots(), run.getWatchUploadedAt(), run.getChanged());
    }
}
