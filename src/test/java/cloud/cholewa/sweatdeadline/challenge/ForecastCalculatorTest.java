package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForecastCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_31 = LocalDate.of(2026, 12, 31);

    private final List<ChallengeSnapshot> snapshots = new ArrayList<>();

    @Test
    void reachingTheGoalOnTheLastDayIsOnTime() {
        closedDays(repeat(10000, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.atRisk()).isFalse();
        assertThat(forecast.finishDate()).isEqualTo(DEC_31);
        assertThat(forecast.daysLate()).isZero();
        assertThat(forecast.recentPerDay()).isEqualByComparingTo("10000");
        assertThat(forecast.dataDays()).isEqualTo(7);
    }

    @Test
    void aRecentSlowdownPutsTheFinishAfterTheEnd() {
        closedDays(concat(repeat(15000, 12), repeat(5000, 7)));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
        assertThat(forecast.atRisk()).isTrue();
        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2027, 1, 6));
        assertThat(forecast.daysLate()).isEqualTo(6);
    }

    @Test
    void aPaceNeverKeptForSoManyDaysIsUnrealistic() {
        closedDays(repeat(8000, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.UNREALISTIC);
        assertThat(forecast.atRisk()).isFalse();
    }

    @Test
    void aRequirementThatWasKeptOnEnoughDaysIsNotUnrealisticEvenWhenLate() {
        closedDays(concat(repeat(30000, 7), repeat(2000, 12)));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
    }

    @Test
    void fewDaysOfDataGiveNoForecastAndNoFlag() {
        reading(18, 9000);
        reading(19, 18000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.TOO_FEW_DAYS);
        assertThat(forecast.atRisk()).isFalse();
        assertThat(forecast.finishDate()).isNull();
    }

    @Test
    void noProgressInTheWindowIsFlaggedWithoutADate() {
        closedDays(concat(repeat(20000, 12), repeat(0, 7)));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.NO_PROGRESS);
        assertThat(forecast.atRisk()).isTrue();
        assertThat(forecast.finishDate()).isNull();
    }

    @Test
    void aGapInTheReadingsIsSpreadOverTheDaysItCovers() {
        closedDays(repeat(10000, 12));
        reading(19, 12 * 10000 + 7 * 10000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.recentPerDay()).isEqualByComparingTo("10000");
        assertThat(forecast.dataDays()).isEqualTo(7);
    }

    @Test
    void jumpyUnitsAreForecastButMarkedApproximate() {
        closedDays(repeat(1, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.ACTIVITIES, ChallengeSource.BADGE, "30"));

        assertThat(forecast.approximate()).isTrue();
        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
    }

    @Test
    void notForecastWhereALinearPaceMeansNothing() {
        closedDays(repeat(10000, 19));

        assertThat(forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.AD_HOC))).isNull();
        assertThat(forecast(challenge(ChallengeUnit.DAYS, ChallengeSource.BADGE))).isNull();
        assertThat(forecast(challenge(ChallengeUnit.COUNT, ChallengeSource.BADGE))).isNull();
    }

    @Test
    void notForecastOnceTheGoalIsReached() {
        closedDays(repeat(20000, 19));

        assertThat(forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE))).isNull();
    }

    private Forecast forecast(Challenge challenge) {
        BigDecimal progress = snapshots.getLast().getProgress();
        Pace pace = ProgressCalculator.pace(challenge, progress, TODAY);
        return ForecastCalculator.of(challenge, pace, ProgressCalculator.history(challenge, snapshots, TODAY), TODAY);
    }

    private static Challenge challenge(ChallengeUnit unit, ChallengeSource source) {
        return challenge(unit, source, "300000");
    }

    private static Challenge challenge(ChallengeUnit unit, ChallengeSource source, String goal) {
        return Challenge.builder()
            .id(1L)
            .source(source)
            .kind(ChallengeKind.CUMULATIVE)
            .unit(unit)
            .goal(new BigDecimal(goal))
            .startDate(DEC_1)
            .endDate(DEC_31)
            .state(ChallengeState.ACTIVE)
            .build();
    }

    private static int[] repeat(int amount, int times) {
        int[] days = new int[times];
        Arrays.fill(days, amount);
        return days;
    }

    private static int[] concat(int[] first, int[] second) {
        int[] all = new int[first.length + second.length];
        System.arraycopy(first, 0, all, 0, first.length);
        System.arraycopy(second, 0, all, first.length, second.length);
        return all;
    }

    private void closedDays(int[] perDay) {
        int total = 0;
        int day = 1;
        for (int amount : perDay) {
            total += amount;
            reading(day++, total);
        }
    }

    private void reading(int dayOfDecember, int progress) {
        snapshots.add(ChallengeSnapshot.builder()
            .challengeId(1L)
            .syncedAt(Instant.parse("2026-12-%02dT22:45:00Z".formatted(dayOfDecember)))
            .progressDate(LocalDate.of(2026, 12, dayOfDecember))
            .progress(BigDecimal.valueOf(progress))
            .closesDay(true)
            .build());
    }
}
