package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * An available challenge as the API and the e-mail show it (docs/api/rest.md).
 *
 * @param phase          {@code UPCOMING} or {@code RUNNING}
 * @param daysToStart    days until the start; only an upcoming challenge has it
 * @param daysRunning    days already elapsed since the start; only a running challenge with a start date
 * @param daysLeft       days to the end, today included; null without an end date
 * @param requiredPerDay what joining today would need per day to finish ({@code goal / daysLeft}); null without a
 *                       goal or an end date
 * @param plannedPerDay  what the challenge asked per day from its first day ({@code goal / all days})
 * @param hiddenAt       when the owner hid it; null while visible
 */
public record AvailableView(
    long id,
    String name,
    String badgeKey,
    Integer categoryId,
    ChallengeUnit unit,
    Integer unitId,
    BigDecimal goal,
    LocalDate startDate,
    LocalDate endDate,
    ChallengePhase phase,
    Long daysToStart,
    Long daysRunning,
    Long daysLeft,
    BigDecimal requiredPerDay,
    BigDecimal plannedPerDay,
    Instant firstSeenAt,
    Instant hiddenAt
) {
}
