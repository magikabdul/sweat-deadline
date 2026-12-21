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
        Rate rate = new Rate(perDay, dataDays, approximate);
        BigDecimal remainingAtDayStart = pace.remaining().add(progressOf(history, today));
        if (unrealistic(pace, history)) {
            return forecast(ForecastStatus.UNREALISTIC, challenge, remainingAtDayStart, rate, today);
        }
        ForecastStatus status = perDay.signum() <= 0 ? ForecastStatus.NO_PROGRESS : ForecastStatus.ON_TIME;
        return forecast(status, challenge, remainingAtDayStart, rate, today);
    }

    /** A delta that also holds earlier days is not known to be today's, so it is not counted as such. */
    private static boolean madeWithinToday(DayProgress day, LocalDate today) {
        return day.date().equals(today) && !day.includesEarlierDays();
    }

    /** What is already made today: the forecast counts today as a whole day, so it starts from the day's start. */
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
     * Day 1 is today: with {@code remainingAtDayStart} left when today began, the goal falls on today plus the whole
     * days needed minus one.
     */
    private static Forecast forecast(ForecastStatus draft, Challenge challenge, BigDecimal remainingAtDayStart,
                                     Rate rate, LocalDate today) {
        if (rate.perDay().signum() <= 0) {
            return new Forecast(draft, draft.atRisk(), null, null, rate.perDay(), rate.dataDays(), rate.approximate());
        }
        long daysNeeded = remainingAtDayStart.divide(rate.perDay(), 0, RoundingMode.CEILING).longValueExact();
        LocalDate finish = today.plusDays(Math.max(daysNeeded - 1, 0));
        long late = ChronoUnit.DAYS.between(challenge.getEndDate(), finish);
        ForecastStatus status = draft == ForecastStatus.ON_TIME && late > 0 ? ForecastStatus.LATE : draft;
        return new Forecast(status, status.atRisk(), finish, late, rate.perDay(), rate.dataDays(), rate.approximate());
    }

    /**
     * The pace still needed is above what the owner has shown. Without any progress so far nothing has been shown, so
     * that is no case for this (it is {@code NO_PROGRESS}). With fewer whole days known than k, the days left or at
     * most {@link #REPEAT_DAYS}, a repeat cannot be judged: the goal is unrealistic only when not even the best day
     * reached the needed pace. Otherwise the k best whole days made less in total than k days at the needed pace; rest
     * days do not count against the owner, a few strong days make up for the others.
     */
    private static boolean unrealistic(Pace pace, List<DayProgress> history) {
        List<BigDecimal> best = history.stream()
            .filter(DayProgress::fullDay)
            .map(DayProgress::delta)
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
