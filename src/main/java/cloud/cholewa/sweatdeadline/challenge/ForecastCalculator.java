package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Finish forecast from the daily history; a pure function (docs/domain/challenges.md, "Finish forecast").
 */
public final class ForecastCalculator {

    /** Days before today whose pace the forecast uses. */
    static final int WINDOW_DAYS = 7;
    /** Fewer measured days than this give no forecast. */
    static final int MIN_DATA_DAYS = 3;
    /** The pace needed must have been reached on this many days, or on as many as are left if fewer. */
    static final int REPEAT_DAYS = 7;

    private static final int SCALE = 3;
    /** Units that count in jumps, so a linear forecast is only a rough guide. */
    private static final Set<ChallengeUnit> JUMPY = Set.of(ChallengeUnit.ACTIVITIES, ChallengeUnit.LIKES);
    /** Units a linear pace says nothing about: a day count or a plain count of occasions. */
    private static final Set<ChallengeUnit> NOT_LINEAR = Set.of(ChallengeUnit.DAYS, ChallengeUnit.COUNT, ChallengeUnit.NONE);

    private ForecastCalculator() {
    }

    /**
     * @param pace    the challenge's required pace on {@code today}
     * @param history one entry per day, see {@link ProgressCalculator#history}
     * @return {@code null} when the challenge is not forecast: finished, not running, without a goal or dates, the
     * weekly step challenge, or a unit a linear pace does not suit
     */
    public static Forecast of(Challenge challenge, Pace pace, List<DayProgress> history, LocalDate today) {
        if (!eligible(challenge, pace)) {
            return null;
        }
        List<Observation> window = window(history, today);
        int dataDays = window.stream().mapToInt(Observation::days).sum();
        boolean approximate = JUMPY.contains(challenge.getUnit());
        if (dataDays < MIN_DATA_DAYS) {
            return new Forecast(ForecastStatus.TOO_FEW_DAYS, false, null, null, null, dataDays, approximate);
        }
        BigDecimal total = window.stream().map(Observation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal perDay = total.divide(BigDecimal.valueOf(dataDays), SCALE, RoundingMode.HALF_UP);
        if (unrealistic(pace, history)) {
            return forecast(ForecastStatus.UNREALISTIC, challenge, pace, perDay, dataDays, approximate, today);
        }
        ForecastStatus status = perDay.signum() <= 0 ? ForecastStatus.NO_PROGRESS : ForecastStatus.ON_TIME;
        return forecast(status, challenge, pace, perDay, dataDays, approximate, today);
    }

    private static boolean eligible(Challenge challenge, Pace pace) {
        return challenge.getSource() != ChallengeSource.AD_HOC
            && challenge.getKind() == ChallengeKind.CUMULATIVE
            && challenge.getGoal() != null && challenge.getGoal().signum() > 0
            && challenge.getStartDate() != null && challenge.getEndDate() != null
            && !NOT_LINEAR.contains(challenge.getUnit())
            && (pace.status() == PaceStatus.ON_TRACK || pace.status() == PaceStatus.BEHIND);
    }

    private static Forecast forecast(ForecastStatus draft, Challenge challenge, Pace pace, BigDecimal perDay,
                                     int dataDays, boolean approximate, LocalDate today) {
        if (perDay.signum() <= 0) {
            return new Forecast(draft, draft.atRisk(), null, null, perDay, dataDays, approximate);
        }
        long daysNeeded = pace.remaining().divide(perDay, 0, RoundingMode.CEILING).longValueExact();
        LocalDate finish = today.plusDays(daysNeeded);
        long late = ChronoUnit.DAYS.between(challenge.getEndDate(), finish);
        ForecastStatus status = draft == ForecastStatus.ON_TIME && late > 0 ? ForecastStatus.LATE : draft;
        return new Forecast(status, status.atRisk(), finish, late, perDay, dataDays, approximate);
    }

    /**
     * The pace still needed has not been reached on as many days as it would have to be repeated: the k-th best
     * whole day so far is below it, where k is the days left, at most {@link #REPEAT_DAYS}, and at most the whole
     * days known.
     */
    private static boolean unrealistic(Pace pace, List<DayProgress> history) {
        List<BigDecimal> best = history.stream()
            .filter(DayProgress::fullDay)
            .map(DayProgress::delta)
            .sorted(Comparator.reverseOrder())
            .toList();
        int repeat = (int) Math.min(Math.min(pace.daysLeft(), REPEAT_DAYS), best.size());
        return repeat > 0 && best.get(repeat - 1).compareTo(pace.requiredPerDay()) < 0;
    }

    private static List<Observation> window(List<DayProgress> history, LocalDate today) {
        LocalDate from = today.minusDays(WINDOW_DAYS);
        return history.stream()
            .filter(day -> !day.date().isBefore(from) && day.date().isBefore(today))
            .map(ForecastCalculator::observation)
            .flatMap(Optional::stream)
            .toList();
    }

    /** A whole day counts as one day; a closed delta spanning earlier days counts as the days it spans. */
    private static Optional<Observation> observation(DayProgress day) {
        return switch (day.quality()) {
            case COMPLETE, FROM_START -> Optional.of(new Observation(day.delta(), 1));
            case SPANS_DAYS -> Optional.of(new Observation(day.delta(), spanned(day)));
            case IN_PROGRESS, NOT_CLOSED, PARTIAL, BASELINE, NO_DATA -> Optional.empty();
        };
    }

    private static int spanned(DayProgress day) {
        return (int) Math.max(1, ChronoUnit.DAYS.between(day.baseDate(), day.date()));
    }

    private record Observation(BigDecimal amount, int days) {
    }
}
