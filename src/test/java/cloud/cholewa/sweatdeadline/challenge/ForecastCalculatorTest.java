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
        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2026, 12, 30));
        assertThat(forecast.daysLate()).isEqualTo(-1);
        assertThat(forecast.recentPerDay()).isEqualByComparingTo("10000");
        assertThat(forecast.dataDays()).isEqualTo(7);
    }

    @Test
    void aRecentSlowdownPutsTheFinishAfterTheEnd() {
        closedDays(concat(repeat(15000, 12), repeat(5000, 7)));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
        assertThat(forecast.atRisk()).isTrue();
        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(forecast.daysLate()).isEqualTo(5);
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
    void withFewDaysKnownAGoalSomeDayReachedIsOnlyLate() {
        threeDays(3000, 3100, 3500);

        Forecast forecast = forecast(challenge(ChallengeUnit.SECONDS, ChallengeSource.BADGE, "150000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
        assertThat(forecast.atRisk()).isTrue();
    }

    @Test
    void withFewDaysKnownAGoalNoDayReachedIsUnrealistic() {
        threeDays(3000, 3100, 3500);

        Forecast forecast = forecast(challenge(ChallengeUnit.SECONDS, ChallengeSource.BADGE, "200000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.UNREALISTIC);
        assertThat(forecast.atRisk()).isFalse();
    }

    @Test
    void withoutAnyProgressSoFarItIsNoProgressNotUnrealistic() {
        threeDays(0, 0, 0);

        Forecast forecast = forecast(challenge(ChallengeUnit.SECONDS, ChallengeSource.BADGE, "150000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.NO_PROGRESS);
        assertThat(forecast.atRisk()).isTrue();
    }

    @Test
    void restDaysDoNotMakeAGoalUnrealistic() {
        int[] runs = new int[19];
        for (int day : new int[] {3, 8, 13, 16}) {
            runs[day - 1] = 10000;
        }
        closedDays(runs);

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "60000", DEC_31));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2026, 12, 26));
    }

    @Test
    void aGoalEndingTodayIsOnTimeWhenTodayIsEnoughAtTheRecentPace() {
        closedDays(repeat(10000, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "200000", TODAY));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(TODAY);
        assertThat(forecast.daysLate()).isZero();
    }

    @Test
    void aGoalEndingTomorrowIsOnTimeWhenTodayAndTomorrowAreEnough() {
        closedDays(repeat(10000, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "210000", TODAY.plusDays(1)));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void whatIsMadeTodayDoesNotMoveTheFinishLater() {
        closedDays(repeat(10000, 19));
        snapshots.add(ChallengeSnapshot.builder()
            .challengeId(1L)
            .syncedAt(Instant.parse("2026-12-20T05:40:00Z"))
            .progressDate(TODAY)
            .progress(BigDecimal.valueOf(195000))
            .closesDay(false)
            .build());

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "210000", TODAY.plusDays(1)));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void todaysReadingThatAlsoHoldsEarlierDaysIsNotCountedAsTodaysProgress() {
        closedDays(repeat(10000, 17));
        snapshots.add(ChallengeSnapshot.builder()
            .challengeId(1L)
            .syncedAt(Instant.parse("2026-12-20T05:40:00Z"))
            .progressDate(TODAY)
            .progress(BigDecimal.valueOf(195000))
            .closesDay(false)
            .build());

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "210000", TODAY.plusDays(1)));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void whatIsMadeTodayAboveTheAverageIsKeptNotThrownAway() {
        closedDays(repeat(10000, 19));
        openToday(TODAY, 19 * 10000 + 32000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "223000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void aBigDayTodayMovesTheFinishEarlier() {
        closedDays(repeat(10000, 19));
        openToday(TODAY, 19 * 10000 + 25000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2026, 12, 29));
    }

    @Test
    void lessThanTheAverageMadeTodayKeepsTheResultOfAnAverageDay() {
        closedDays(repeat(10000, 19));
        openToday(TODAY, 19 * 10000 + 5000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.finishDate()).isEqualTo(LocalDate.of(2026, 12, 30));
    }

    @Test
    void whatIsLeftOnTheLastDayThatFitsTheAverageIsOnTime() {
        closedDays(repeat(10000, 30));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "305000"), DEC_31);

        assertThat(forecast.status()).isEqualTo(ForecastStatus.ON_TIME);
        assertThat(forecast.finishDate()).isEqualTo(DEC_31);
    }

    @Test
    void oneTypicalSessionIsEnoughOnTheLastDayEvenWithALowMean() {
        closedDays(everyFewDays(10000, 30));

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "50000"), DEC_31);

        assertThat(forecast.status()).isEqualTo(ForecastStatus.WITHIN_REACH);
        assertThat(forecast.atRisk()).isFalse();
    }

    @Test
    void aRemainderAboveOneTypicalSessionStaysFlagged() {
        closedDays(everyFewDays(10000, 19));

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "70000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
        assertThat(forecast.atRisk()).isTrue();
    }

    @Test
    void todaysSessionAloneIsATypicalOne() {
        closedDays(repeat(0, 19));
        openToday(TODAY, 8000);

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "12000"));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.WITHIN_REACH);
    }

    @Test
    void withoutWholeDaysKnownThereIsNoTypicalSessionAndTheFlagStays() {
        reading(10, 50000);
        reading(19, 150000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.LATE);
        assertThat(forecast.atRisk()).isTrue();
    }

    @Test
    void nothingMadeAfterThreeQuartersOfTheTimeIsUnrealistic() {
        closedDays(repeat(0, 23));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE), LocalDate.of(2026, 12, 24));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.UNREALISTIC);
        assertThat(forecast.atRisk()).isFalse();
        assertThat(forecast.finishDate()).isNull();
    }

    @Test
    void nothingMadeBeforeThreeQuartersOfTheTimeIsStillNoProgress() {
        closedDays(repeat(0, 22));

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE), LocalDate.of(2026, 12, 23));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.NO_PROGRESS);
        assertThat(forecast.atRisk()).isTrue();
    }

    @Test
    void whatIsMadeTodayCountsAsADayWhenJudgingWhetherAGoalIsUnrealistic() {
        closedDays(repeat(3000, 19));
        openToday(TODAY, 19 * 3000 + 20000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE, "100000", TODAY.plusDays(2)));

        assertThat(forecast.status()).isNotEqualTo(ForecastStatus.UNREALISTIC);
    }

    @Test
    void restDaysStillCountAsKnownDaysWhenJudgingWhetherAGoalIsUnrealistic() {
        int[] days = new int[19];
        days[8] = 2;
        closedDays(days);
        openToday(TODAY, 2 + 150);

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "452", TODAY.plusDays(2)));

        assertThat(forecast.status()).isEqualTo(ForecastStatus.UNREALISTIC);
        assertThat(forecast.atRisk()).isFalse();
    }

    @Test
    void todaysClosedDayIsCountedOnceInTheTypicalSession() {
        int[] days = new int[20];
        days[2] = 1000;
        days[19] = 10000;
        closedDays(days);

        Forecast forecast = forecast(challenge(ChallengeUnit.DISTANCE_M, ChallengeSource.BADGE, "16000", TODAY.plusDays(1)));

        assertThat(forecast.status()).isNotEqualTo(ForecastStatus.WITHIN_REACH);
    }

    @Test
    void aChallengeThatWasLeftIsNotForecast() {
        closedDays(repeat(10000, 19));
        Challenge left = challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE).toBuilder().state(ChallengeState.LEFT).build();

        assertThat(forecast(left)).isNull();
    }

    @Test
    void aSpanReachingBeforeTheWindowIsCutToIt() {
        closedDays(repeat(10000, 5));
        reading(19, 5 * 10000 + 14 * 10000);

        Forecast forecast = forecast(challenge(ChallengeUnit.STEPS, ChallengeSource.BADGE));

        assertThat(forecast.dataDays()).isEqualTo(7);
        assertThat(forecast.recentPerDay()).isEqualByComparingTo("10000");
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
        return forecast(challenge, TODAY);
    }

    private Forecast forecast(Challenge challenge, LocalDate today) {
        BigDecimal progress = snapshots.getLast().getProgress();
        Pace pace = ProgressCalculator.pace(challenge, progress, today);
        return ForecastCalculator.of(challenge, pace, ProgressCalculator.history(challenge, snapshots, today), today);
    }

    /** A session of the given size every seventh day starting on day 3, rest days between. */
    private static int[] everyFewDays(int session, int days) {
        int[] runs = new int[days];
        for (int day = 3; day <= days; day += 7) {
            runs[day - 1] = session;
        }
        return runs;
    }

    /** A reading taken during {@code date}, which does not close the day. */
    private void openToday(LocalDate date, int progress) {
        snapshots.add(ChallengeSnapshot.builder()
            .challengeId(1L)
            .syncedAt(date.atTime(5, 40).toInstant(java.time.ZoneOffset.UTC))
            .progressDate(date)
            .progress(BigDecimal.valueOf(progress))
            .closesDay(false)
            .build());
    }

    private static Challenge challenge(ChallengeUnit unit, ChallengeSource source) {
        return challenge(unit, source, "300000");
    }

    private static Challenge challenge(ChallengeUnit unit, ChallengeSource source, String goal) {
        return challenge(unit, source, goal, DEC_31);
    }

    private static Challenge challenge(ChallengeUnit unit, ChallengeSource source, String goal, LocalDate end) {
        return Challenge.builder()
            .id(1L)
            .source(source)
            .kind(ChallengeKind.CUMULATIVE)
            .unit(unit)
            .goal(new BigDecimal(goal))
            .startDate(DEC_1)
            .endDate(end)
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

    /** A baseline reading on 16 December, then three whole days. */
    private void threeDays(int first, int second, int third) {
        reading(16, 100000);
        reading(17, 100000 + first);
        reading(18, 100000 + first + second);
        reading(19, 100000 + first + second + third);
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
