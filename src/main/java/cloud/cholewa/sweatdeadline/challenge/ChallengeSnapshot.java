package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * Garmin's running total of one challenge at one synchronisation.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("challenge_snapshot")
public class ChallengeSnapshot {

    @Id
    private Long id;
    private Long challengeId;
    private Long syncRunId;
    private Instant syncedAt;
    /** The day the value belongs to: the day of the read, but never after the challenge's end date. */
    private LocalDate progressDate;
    private BigDecimal progress;
    private boolean earned;
    /**
     * Whether this reading closes its day: taken at or after the evening synchronisation's time of that day, or
     * a final value read on a later day. Decided when written, see {@link DayClosing}.
     */
    private boolean closesDay;
    private SnapshotSource source;
}
