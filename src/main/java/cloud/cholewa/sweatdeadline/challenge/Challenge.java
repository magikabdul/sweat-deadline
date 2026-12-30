package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * A joined Garmin challenge, one row per challenge ever seen (docs/domain/challenges.md).
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("challenge")
public class Challenge {

    @Id
    private Long id;
    private ChallengeSource source;
    private String garminUuid;
    private String name;
    private String badgeKey;
    private ChallengeKind kind;
    private Integer categoryId;
    private ChallengeUnit unit;
    private Integer unitId;
    /** In the base unit; {@code null} when there is no measurable goal. */
    private BigDecimal goal;
    private LocalDate startDate;
    private LocalDate endDate;
    /** The owner's place at the latest read; only an ad-hoc challenge has one. */
    private Integer ranking;
    /** Steps of the player the owner's place is measured against ({@code GarminStanding.rivalSteps}). */
    private BigDecimal rivalProgress;
    /** When the final place of an ended week was recorded; {@code null} while it is not final. */
    private Instant rankingFinalAt;
    private ChallengeState state;
    private Instant firstSeenAt;
    /** {@code null} when the challenge was already joined at the first import (join date unknown). */
    private Instant joinedSeenAt;
    private Instant lastSeenAt;
    /** Garmin's local time of reaching the goal. */
    private LocalDateTime earnedAt;
    /** When the application first saw it earned; {@code null} for one earned before that was recorded. */
    private Instant earnedSeenAt;
    private Instant closedAt;
    private FinalSource finalSource;
}
