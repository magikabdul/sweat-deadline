package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;

/**
 * What is still needed to finish on time, all values in the challenge's base unit.
 *
 * @param status          where the challenge stands
 * @param daysLeft        days left including today; {@code null} without an end date
 * @param remaining       goal minus progress, never below 0; {@code null} without a goal
 * @param requiredPerDay  remaining spread over the days left; {@code null} when not applicable
 * @param plannedPerDay   goal spread evenly over the whole challenge; {@code null} when not applicable
 * @param expectedByToday progress an even pace would have reached by the start of today
 * @param paceRatio       required per day divided by planned per day: above 1 means catching up; sorts by risk
 */
public record Pace(
    PaceStatus status,
    Long daysLeft,
    BigDecimal remaining,
    BigDecimal requiredPerDay,
    BigDecimal plannedPerDay,
    BigDecimal expectedByToday,
    BigDecimal paceRatio
) {
}
