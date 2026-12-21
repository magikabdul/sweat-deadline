package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.relational.core.mapping.Table;

/**
 * A badge challenge Garmin offers and the owner has not joined (docs/domain/challenges.md, "Available challenges").
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("available_challenge")
public class AvailableChallenge {

    @Id
    private Long id;
    private String garminUuid;
    private String name;
    private String badgeKey;
    private Integer categoryId;
    private ChallengeUnit unit;
    private Integer unitId;
    /** In the base unit; {@code null} when there is no measurable goal. */
    private BigDecimal goal;
    private LocalDate startDate;
    private LocalDate endDate;
    /** Whether the latest successful read listed it; a failed read changes nothing. */
    private boolean listed;
    private Instant firstSeenAt;
    private Instant lastSeenAt;
    /**
     * When the owner chose "not interested"; {@code null} while it is not hidden. Read-only for {@code save}: only
     * {@link AvailableChallengeRepository#setHiddenAt} writes it, so a synchronisation never overwrites a decision.
     */
    @ReadOnlyProperty
    private Instant hiddenAt;
}
