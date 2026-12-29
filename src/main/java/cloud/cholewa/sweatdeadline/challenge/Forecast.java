package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * When the goal is reached if the recent pace holds, and whether the challenge is at risk because of it.
 *
 * @param status       the outcome
 * @param atRisk       true for {@code LATE} and {@code NO_PROGRESS}: still to be saved. Not for {@code UNREALISTIC}: that goal is
 *                     practically lost, so it is no reason to hurry; nor for {@code WITHIN_REACH}: one typical session is enough
 * @param finishDate   the day the goal is reached at the recent pace; {@code null} without a usable pace
 * @param daysLate     days between the end date and {@code finishDate}: positive after the end, negative (or 0)
 *                     when the goal is reached in time; {@code null} without a finish date
 * @param recentPerDay the recent pace, in the challenge's base unit per day; {@code null} with too few days
 * @param dataDays     measured days behind the pace, at most the 7-day window (a span reaching before it is cut)
 * @param approximate  the unit counts in jumps (activities, likes), so the date is only a rough guide
 */
public record Forecast(
    ForecastStatus status,
    boolean atRisk,
    LocalDate finishDate,
    Long daysLate,
    BigDecimal recentPerDay,
    int dataDays,
    boolean approximate
) {
}
