package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * One synchronisation attempt, kept also when it failed.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("sync_run")
public class SyncRun {

    @Id
    private Long id;
    private SyncTrigger trigger;
    private Instant startedAt;
    private Instant finishedAt;
    private SyncStatus status;
    private SourceStatus badgeStatus;
    private SourceStatus virtualStatus;
    private SourceStatus adHocStatus;
    /** The list of badge challenges not joined; null when it was not due or the run predates migration V9. */
    private SourceStatus availableStatus;
    /** The badge lists (streaks and badges); null when it was not due or the run predates migration V10. */
    private SourceStatus badgeProgressStatus;
    /** Why the list failed: a {@link cloud.cholewa.sweatdeadline.garmin.GarminFailure} name; null when it did not. */
    private String badgeErrorCode;
    private String virtualErrorCode;
    private String adHocErrorCode;
    private String availableErrorCode;
    private String badgeProgressErrorCode;
    /** A {@link cloud.cholewa.sweatdeadline.garmin.GarminFailure} name, or {@code INTERNAL}. */
    private String errorCode;
    /** Short description, never a token or a payload. */
    private String error;
    private Integer challenges;
    private Integer snapshots;
    /** When the watch had last uploaded to Garmin, as known when the run started; null when not known. */
    private Instant watchUploadedAt;
    /** Challenges whose progress or earned flag differs from their previous reading. */
    private Integer changed;
}
