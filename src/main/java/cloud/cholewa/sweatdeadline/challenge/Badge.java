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
 * A Garmin badge with a target that is not a challenge: a streak such as thirty nights of sleep, or a total such as
 * a hundred yoga sessions (docs/domain/badges.md).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("badge")
public class Badge {

    @Id
    private Long id;
    private Long garminBadgeId;
    private String badgeKey;
    private String name;
    private Integer categoryId;
    private ChallengeUnit unit;
    private Integer unitId;
    private BigDecimal target;
    /** Current value in the unit; {@code null} while not known: an earned badge is read only while tracked. */
    private BigDecimal progress;
    private Instant progressReadAt;
    /** Garmin type 3: it can be earned again after the target was reached. */
    private boolean repeatable;
    private int earnedNumber;
    private LocalDate earnedDate;
    /** When the application first saw it earned (again); {@code null} for one earned before that was recorded. */
    private Instant earnedSeenAt;
    /** Whether the latest successful read listed it; a failed read changes nothing. */
    private boolean listed;
    private Instant firstSeenAt;
    private Instant lastSeenAt;
    /**
     * When the owner chose to follow it. Read-only for {@code save}: only {@link BadgeRepository} writes it, so a
     * synchronisation never overwrites a decision.
     */
    @ReadOnlyProperty
    private Instant trackedAt;
    /** When the owner chose "not interested"; read-only for {@code save} like {@link #trackedAt}. */
    @ReadOnlyProperty
    private Instant hiddenAt;
}
