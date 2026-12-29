package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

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

    /** Zero progress is called unrealistic once this share of the challenge's days (QUARTERS_PASSED of QUARTERS) is over. */
    private static final int QUARTERS_PASSED = 3;
    private static final int QUARTERS = 4;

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
        Rate rate = new Rate(perDay, dataDays, approximate);
        BigDecimal madeToday = progressOf(history, today);
        List<DayProgress> past = history.stream().filter(day -> isBefore(day, today)).toList();
        ForecastStatus draft = draft(challenge, pace, past, rate, madeToday, today);
        Forecast forecast = forecast(draft, pace, madeToday, rate, challenge, today);
        return fitsOneSession(pace, past, madeToday) ? withinReach(forecast) : forecast;
    }

    /** A flagged challenge whose remainder fits one typical session is not at risk. */
    private static Forecast withinReach(Forecast forecast) {
        return forecast.atRisk()
            ? new Forecast(ForecastStatus.WITHIN_REACH, false, forecast.finishDate(), forecast.daysLate(),
            forecast.recentPerDay(), forecast.dataDays(), forecast.approximate())
            : forecast;
    }

    private static ForecastStatus draft(Challenge challenge, Pace pace, List<DayProgress> history, Rate rate,
                                        BigDecimal madeToday, LocalDate today) {
        if (untouched(challenge, pace, today) || unrealistic(pace, history, madeToday)) {
            return ForecastStatus.UNREALISTIC;
        }
        return rate.perDay().signum() <= 0 ? ForecastStatus.NO_PROGRESS : ForecastStatus.ON_TIME;
    }

    /**
     * Nothing at all is made and {@link #QUARTERS_PASSED} of {@link #QUARTERS} of the challenge's days are over (today
     * counts as a day): for a 31-day month from day 24. As soon as anything is recorded the normal rules apply.
     */
    private static boolean untouched(Challenge challenge, Pace pace, LocalDate today) {
        long dayNumber = ChronoUnit.DAYS.between(challenge.getStartDate(), today) + 1;
        long totalDays = ChronoUnit.DAYS.between(challenge.getStartDate(), challenge.getEndDate()) + 1;
        return pace.remaining().compareTo(challenge.getGoal()) >= 0
            && dayNumber * QUARTERS >= totalDays * QUARTERS_PASSED;
    }

    /**
     * What is left fits one typical active day: the median of the whole days with progress above zero, today's
     * progress so far included when it is above zero (the lower of the two middle values for an even count). Someone
     * who trains every few days for an hour has a low daily mean, but one such session still finishes the goal.
     */
    private static boolean fitsOneSession(Pace pace, List<DayProgress> history, BigDecimal madeToday) {
        List<BigDecimal> active = activeDays(history, madeToday).sorted().toList();
        return !active.isEmpty() && pace.remaining().compareTo(active.get((active.size() - 1) / 2)) <= 0;
    }

    /** The whole days known, plus today's progress so far, each above zero. */
    private static Stream<BigDecimal> activeDays(List<DayProgress> history, BigDecimal madeToday) {
        return Stream.concat(history.stream().filter(DayProgress::fullDay).map(DayProgress::delta), Stream.of(madeToday))
            .filter(ForecastCalculator::positive);
    }

    private static boolean positive(BigDecimal amount) {
        return amount.signum() > 0;
    }

    /** Today is counted through {@code madeToday} only, also once the evening sync has closed it. */
    private static boolean isBefore(DayProgress day, LocalDate today) {
        return day.date().isBefore(today);
    }

    /** A delta that also holds earlier days is not known to be today's, so it is not counted as such. */
    private static boolean madeWithinToday(DayProgress day, LocalDate today) {
        return day.date().equals(today) && !day.includesEarlierDays();
    }

    /** What is already made today (0 when unknown): today is worth the larger of an average day and this. */
    private static BigDecimal progressOf(List<DayProgress> history, LocalDate today) {
        return history.stream()
            .filter(day -> madeWithinToday(day, today))
            .map(DayProgress::delta)
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(BigDecimal.ZERO)
            .max(BigDecimal.ZERO);
    }

    private static boolean eligible(Challenge challenge, Pace pace) {
        return challenge.getSource() != ChallengeSource.AD_HOC
            && challenge.getState() == ChallengeState.ACTIVE
            && challenge.getKind() == ChallengeKind.CUMULATIVE
            && challenge.getGoal() != null && challenge.getGoal().signum() > 0
            && challenge.getStartDate() != null && challenge.getEndDate() != null
            && !NOT_LINEAR.contains(challenge.getUnit())
            && (pace.status() == PaceStatus.ON_TRACK || pace.status() == PaceStatus.BEHIND);
    }

    /**
     * Today is worth the larger of an average day and what is already made (a surplus is not thrown away); what is
     * left after it is spread over the days from tomorrow at the recent pace.
     */
    private static Forecast forecast(ForecastStatus draft, Pace pace, BigDecimal madeToday, Rate rate,
                                     Challenge challenge, LocalDate today) {
        if (rate.perDay().signum() <= 0) {
            return new Forecast(draft, draft.atRisk(), null, null, rate.perDay(), rate.dataDays(), rate.approximate());
        }
        BigDecimal afterToday = pace.remaining().add(madeToday).subtract(rate.perDay().max(madeToday)).max(BigDecimal.ZERO);
        long daysAfterToday = afterToday.divide(rate.perDay(), 0, RoundingMode.CEILING).longValueExact();
        LocalDate finish = today.plusDays(daysAfterToday);
        long late = ChronoUnit.DAYS.between(challenge.getEndDate(), finish);
        ForecastStatus status = draft == ForecastStatus.ON_TIME && late > 0 ? ForecastStatus.LATE : draft;
        return new Forecast(status, status.atRisk(), finish, late, rate.perDay(), rate.dataDays(), rate.approximate());
    }

    /**
     * The pace still needed is above what the owner has shown. Without any progress so far nothing has been shown, so
     * that is no case for this (it is {@code NO_PROGRESS}). With fewer whole days known than k, the days left or at
     * most {@link #REPEAT_DAYS}, a repeat cannot be judged: the goal is unrealistic only when not even the best day
     * reached the needed pace. Otherwise the k best whole days made less in total than k days at the needed pace; rest
     * days do not count against the owner, a few strong days make up for the others. What is already made today
     * counts as one more day: it shows what the owner can do in a day, even if the day is not over.
     */
    private static boolean unrealistic(Pace pace, List<DayProgress> history, BigDecimal madeToday) {
        List<BigDecimal> best = Stream.concat(
                history.stream().filter(DayProgress::fullDay).map(DayProgress::delta),
                Stream.of(madeToday).filter(ForecastCalculator::positive))
            .sorted(Comparator.reverseOrder())
            .toList();
        if (best.isEmpty() || best.getFirst().signum() <= 0) {
            return false;
        }
        int repeat = (int) Math.min(pace.daysLeft(), REPEAT_DAYS);
        if (best.size() < repeat) {
            return best.getFirst().compareTo(pace.requiredPerDay()) < 0;
        }
        BigDecimal made = best.stream().limit(repeat).reduce(BigDecimal.ZERO, BigDecimal::add);
        return made.compareTo(pace.requiredPerDay().multiply(BigDecimal.valueOf(repeat))) < 0;
    }

    private static List<Observation> window(List<DayProgress> history, LocalDate today) {
        LocalDate from = today.minusDays(WINDOW_DAYS);
        return history.stream()
            .filter(day -> inWindow(day, from, today))
            .map(day -> observation(day, from))
            .flatMap(Optional::stream)
            .toList();
    }

    private static boolean inWindow(DayProgress day, LocalDate from, LocalDate today) {
        return !day.date().isBefore(from) && day.date().isBefore(today);
    }

    /** A whole day counts as one day; a closed delta spanning earlier days counts as the days it spans. */
    private static Optional<Observation> observation(DayProgress day, LocalDate from) {
        return switch (day.quality()) {
            case COMPLETE, FROM_START -> Optional.of(new Observation(day.delta(), 1));
            case SPANS_DAYS -> Optional.of(spanned(day, from));
            case IN_PROGRESS, NOT_CLOSED, PARTIAL, BASELINE, NO_DATA -> Optional.empty();
        };
    }

    /** The part of a span that lies in the window, with the same share of the amount. */
    private static Observation spanned(DayProgress day, LocalDate from) {
        long span = Math.max(1, ChronoUnit.DAYS.between(day.baseDate(), day.date()));
        long inside = Math.min(span, ChronoUnit.DAYS.between(from.minusDays(1), day.date()));
        BigDecimal share = day.delta().multiply(BigDecimal.valueOf(inside))
            .divide(BigDecimal.valueOf(span), SCALE, RoundingMode.HALF_UP);
        return new Observation(share, (int) inside);
    }

    private record Observation(BigDecimal amount, int days) {
    }

    private record Rate(BigDecimal perDay, int dataDays, boolean approximate) {
    }
}
