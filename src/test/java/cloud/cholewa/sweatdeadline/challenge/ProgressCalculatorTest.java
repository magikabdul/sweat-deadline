package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressCalculatorTest {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);
    private static final LocalDate LATER = LocalDate.of(2027, 2, 1);

    private final List<ChallengeSnapshot> snapshots = new ArrayList<>();

    @Test
    void aDayWithAReadingOfThePreviousDayIsComplete() {
        reading("2026-12-09T22:45:00Z", 9, "1000");
        reading("2026-12-10T05:40:00Z", 10, "1200");
        reading("2026-12-10T22:45:00Z", 10, "1500");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 10), LATER);

        assertThat(day.quality()).isEqualTo(DeltaQuality.COMPLETE);
        assertThat(day.delta()).isEqualByComparingTo("500");
        assertThat(day.progress()).isEqualByComparingTo("1500");
        assertThat(day.baseDate()).isEqualTo(LocalDate.of(2026, 12, 9));
    }

    @Test
    void missingDaysAreCoveredByTheNextReadingAndSaidSo() {
        reading("2026-12-07T22:45:00Z", 7, "1000");
        reading("2026-12-10T22:45:00Z", 10, "4000");

        assertThat(ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 9), LATER).quality())
            .isEqualTo(DeltaQuality.NO_DATA);
        DayProgress day = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 10), LATER);
        assertThat(day.quality()).isEqualTo(DeltaQuality.SPANS_DAYS);
        assertThat(day.baseDate()).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(day.delta()).isEqualByComparingTo("3000");
    }

    @Test
    void aChallengeThatStartedThatDayCountsFromZero() {
        reading("2026-12-01T22:45:00Z", 1, "8000");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, DEC_1, LATER);

        assertThat(day.quality()).isEqualTo(DeltaQuality.FROM_START);
        assertThat(day.delta()).isEqualByComparingTo("8000");
    }

    @Test
    void theFirstReadingOfAChallengeInProgressIsABaselineNotADaysProgress() {
        reading("2026-12-15T05:40:00Z", 15, "150000");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 15), LATER);

        assertThat(day.quality()).isEqualTo(DeltaQuality.BASELINE);
        assertThat(day.delta()).isNull();
        assertThat(day.progress()).isEqualByComparingTo("150000");
    }

    @Test
    void aSecondReadingOnTheFirstDayGivesAPartialDelta() {
        reading("2026-12-15T05:40:00Z", 15, "150000");
        reading("2026-12-15T22:45:00Z", 15, "158000");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 15), LATER);

        assertThat(day.quality()).isEqualTo(DeltaQuality.PARTIAL);
        assertThat(day.delta()).isEqualByComparingTo("8000");
        assertThat(day.baseAt()).isEqualTo(Instant.parse("2026-12-15T05:40:00Z"));
    }

    @Test
    void aFinalValueReadTheNextMorningBelongsToTheLastDay() {
        reading("2026-12-30T22:45:00Z", 30, "280000");
        reading("2026-12-31T22:45:00Z", 31, "290000");
        reading("2027-01-01T05:40:00Z", 31, "301000");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, DEC_31, LATER);

        assertThat(day.delta()).isEqualByComparingTo("21000");
        assertThat(day.quality()).isEqualTo(DeltaQuality.COMPLETE);
    }

    @Test
    void aDayWithoutItsEveningReadingIsNotClosedAndItsNextDayIncludesTheRest() {
        reading("2026-12-09T22:45:00Z", 9, "1000");
        reading("2026-12-10T05:40:00Z", 10, "1100");
        reading("2026-12-11T22:45:00Z", 11, "3000");

        DayProgress notClosed = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 10), LATER);
        assertThat(notClosed.quality()).isEqualTo(DeltaQuality.NOT_CLOSED);
        assertThat(notClosed.delta()).isEqualByComparingTo("100");
        assertThat(notClosed.fullDay()).isFalse();
        assertThat(notClosed.endAt()).isEqualTo(Instant.parse("2026-12-10T05:40:00Z"));

        DayProgress today = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10));
        assertThat(today.quality()).isEqualTo(DeltaQuality.IN_PROGRESS);

        DayProgress next = ProgressCalculator.day(steps(), snapshots, LocalDate.of(2026, 12, 11), LATER);
        assertThat(next.quality()).isEqualTo(DeltaQuality.SPANS_DAYS);
        assertThat(next.includesEarlierDays()).isTrue();
        assertThat(next.closed()).isTrue();
        assertThat(next.baseAt()).isEqualTo(Instant.parse("2026-12-10T05:40:00Z"));
        assertThat(next.delta()).isEqualByComparingTo("1900");
    }

    @Test
    void aChallengeStartingTodayIsInProgressUntilClosed() {
        reading("2026-12-01T05:40:00Z", 1, "500");

        DayProgress day = ProgressCalculator.day(steps(), snapshots, DEC_1, DEC_1);

        assertThat(day.quality()).isEqualTo(DeltaQuality.IN_PROGRESS);
        assertThat(day.delta()).isEqualByComparingTo("500");
        assertThat(day.baseDate()).isNull();
    }

    @Test
    void historyRunsFromTheFirstReadingToTodayOrTheEnd() {
        reading("2026-12-08T22:45:00Z", 8, "1000");
        reading("2026-12-10T22:45:00Z", 10, "3000");

        List<DayProgress> running = ProgressCalculator.history(steps(), snapshots, LocalDate.of(2026, 12, 11));
        assertThat(running).extracting(DayProgress::quality).containsExactly(
            DeltaQuality.BASELINE, DeltaQuality.NO_DATA, DeltaQuality.SPANS_DAYS, DeltaQuality.NO_DATA);

        Challenge ended = steps().toBuilder().state(ChallengeState.ENDED).build();
        assertThat(ProgressCalculator.history(ended, snapshots, LocalDate.of(2027, 1, 5))).hasSize(3);
        assertThat(ProgressCalculator.history(steps(), List.of(), DEC_31)).isEmpty();
    }

    @Test
    void paceSpreadsTheRemainingGoalOverTheDaysLeftIncludingToday() {
        Pace pace = ProgressCalculator.pace(steps(), new BigDecimal("100000"), LocalDate.of(2026, 12, 11));

        assertThat(pace.daysLeft()).isEqualTo(21);
        assertThat(pace.remaining()).isEqualByComparingTo("210000");
        assertThat(pace.requiredPerDay()).isEqualByComparingTo("10000");
        assertThat(pace.plannedPerDay()).isEqualByComparingTo("10000");
        assertThat(pace.expectedByToday()).isEqualByComparingTo("100000");
        assertThat(pace.paceRatio()).isEqualByComparingTo("1");
        assertThat(pace.status()).isEqualTo(PaceStatus.ON_TRACK);

        assertThat(ProgressCalculator.pace(steps(), new BigDecimal("99999"), LocalDate.of(2026, 12, 11)).status())
            .isEqualTo(PaceStatus.BEHIND);
        assertThat(ProgressCalculator.pace(steps(), null, DEC_31).requiredPerDay()).isEqualByComparingTo("310000");
    }

    @Test
    void paceStatesOutsideTheRunningPeriod() {
        assertThat(ProgressCalculator.pace(steps(), new BigDecimal("310000"), DEC_31).status()).isEqualTo(PaceStatus.DONE);
        Challenge earned = steps().toBuilder().earnedAt(LocalDateTime.of(2026, 12, 20, 18, 0)).build();
        assertThat(ProgressCalculator.pace(earned, new BigDecimal("1"), DEC_31).status()).isEqualTo(PaceStatus.DONE);
        assertThat(ProgressCalculator.pace(steps(), new BigDecimal("1000"), LocalDate.of(2027, 1, 1)).status())
            .isEqualTo(PaceStatus.MISSED);
        Pace upcoming = ProgressCalculator.pace(steps(), null, LocalDate.of(2026, 11, 28));
        assertThat(upcoming.status()).isEqualTo(PaceStatus.UPCOMING);
        assertThat(upcoming.daysLeft()).isEqualTo(31);
        Challenge oneTime = steps().toBuilder().kind(ChallengeKind.ONE_TIME).goal(null).build();
        assertThat(ProgressCalculator.pace(oneTime, BigDecimal.ZERO, LocalDate.of(2026, 12, 11)).status())
            .isEqualTo(PaceStatus.NOT_APPLICABLE);
        Challenge virtual = steps().toBuilder().startDate(null).endDate(null).build();
        Pace noDates = ProgressCalculator.pace(virtual, new BigDecimal("1000"), LocalDate.of(2026, 12, 11));
        assertThat(noDates.status()).isEqualTo(PaceStatus.NOT_APPLICABLE);
        assertThat(noDates.daysLeft()).isNull();
        assertThat(noDates.remaining()).isEqualByComparingTo("309000");
    }

    @Test
    void phaseAndPercent() {
        assertThat(ProgressCalculator.phase(steps(), LocalDate.of(2026, 11, 30))).isEqualTo(ChallengePhase.UPCOMING);
        assertThat(ProgressCalculator.phase(steps(), DEC_31)).isEqualTo(ChallengePhase.RUNNING);
        assertThat(ProgressCalculator.phase(steps(), LocalDate.of(2027, 1, 1))).isEqualTo(ChallengePhase.ENDED);
        assertThat(ProgressCalculator.phase(steps().toBuilder().state(ChallengeState.LEFT).build(), DEC_31))
            .isEqualTo(ChallengePhase.LEFT);
        assertThat(ProgressCalculator.percent(new BigDecimal("300000"), new BigDecimal("75000"))).isEqualByComparingTo("25.0");
        assertThat(ProgressCalculator.percent(new BigDecimal("300000"), new BigDecimal("400000"))).isEqualByComparingTo("100");
        assertThat(ProgressCalculator.percent(null, new BigDecimal("1"))).isNull();
    }

    @Test
    void readingsAfterTheEndOrForVirtualChallengesGetTheRightDay() {
        assertThat(SnapshotWriter.progressDate(steps(), LocalDate.of(2027, 1, 1))).isEqualTo(DEC_31);
        assertThat(SnapshotWriter.progressDate(steps(), LocalDate.of(2026, 12, 5))).isEqualTo(LocalDate.of(2026, 12, 5));
        Challenge virtual = steps().toBuilder().startDate(null).endDate(null).state(ChallengeState.ENDED)
            .earnedAt(LocalDateTime.of(2026, 12, 20, 18, 0)).build();
        assertThat(SnapshotWriter.progressDate(virtual, LocalDate.of(2026, 12, 22))).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(SnapshotWriter.progressDate(virtual.toBuilder().earnedAt(null).build(), LocalDate.of(2026, 12, 22)))
            .isEqualTo(LocalDate.of(2026, 12, 22));
    }

    private static Challenge steps() {
        return Challenge.builder()
            .id(1L)
            .source(ChallengeSource.BADGE)
            .kind(ChallengeKind.CUMULATIVE)
            .unit(ChallengeUnit.STEPS)
            .goal(new BigDecimal("310000"))
            .startDate(DEC_1)
            .endDate(DEC_31)
            .state(ChallengeState.ACTIVE)
            .build();
    }

    /**
     * A reading; it closes its day when taken at 23:xx Warsaw (22:xx UTC in December) or on a later day.
     */
    private void reading(String at, int dayOfDecember, String progress) {
        Instant syncedAt = Instant.parse(at);
        LocalDate progressDate = LocalDate.of(2026, 12, dayOfDecember);
        boolean closes = syncedAt.atZone(java.time.ZoneOffset.UTC).getHour() >= 22
            || progressDate.isBefore(syncedAt.atZone(java.time.ZoneOffset.UTC).toLocalDate());
        snapshots.add(ChallengeSnapshot.builder()
            .challengeId(1L)
            .syncedAt(syncedAt)
            .progressDate(progressDate)
            .progress(new BigDecimal(progress))
            .closesDay(closes)
            .build());
    }
}
