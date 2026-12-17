package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Progress of one challenge on one day.
 *
 * @param date                the day
 * @param progress            Garmin's running total at the day's last reading; {@code null} without a reading
 * @param delta               progress made, see {@code quality}; {@code null} when unknown
 * @param quality             what the delta covers
 * @param baseDate            day of the reading the delta counts from; {@code null} for a base of 0
 * @param baseAt              time of that reading; {@code null} for a base of 0
 * @param endAt               time of the day's last reading
 * @param closed              whether the day's last reading closes the day (taken after the evening run's time)
 * @param includesEarlierDays the delta also holds progress made before {@code date} (its base is not a closing
 *                            reading of the previous day)
 * @param fullDay             the delta is exactly the day's progress: quality {@code COMPLETE} or {@code FROM_START}
 */
public record DayProgress(
    LocalDate date,
    BigDecimal progress,
    BigDecimal delta,
    DeltaQuality quality,
    LocalDate baseDate,
    Instant baseAt,
    Instant endAt,
    boolean closed,
    boolean includesEarlierDays,
    boolean fullDay
) {

    static DayProgress noData(LocalDate date) {
        return new DayProgress(date, null, null, DeltaQuality.NO_DATA, null, null, null, false, false, false);
    }

    static DayProgress of(LocalDate date, ChallengeSnapshot end, BigDecimal delta, DeltaQuality quality,
                          ChallengeSnapshot base, boolean includesEarlierDays) {
        return new DayProgress(date, end.getProgress(), delta, quality,
            base != null ? base.getProgressDate() : null,
            base != null ? base.getSyncedAt() : null,
            end.getSyncedAt(),
            end.isClosesDay(),
            includesEarlierDays,
            quality == DeltaQuality.COMPLETE || quality == DeltaQuality.FROM_START);
    }
}
