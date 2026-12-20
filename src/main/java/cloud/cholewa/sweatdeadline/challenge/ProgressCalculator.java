package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Daily delta, history and required pace from stored snapshots; pure functions (docs/domain/challenges.md).
 */
public final class ProgressCalculator {

    private static final int SCALE = 3;
    private static final Comparator<ChallengeSnapshot> LATEST_READING = Comparator
        .comparing(ChallengeSnapshot::getProgressDate)
        .thenComparing(ChallengeSnapshot::getSyncedAt);

    private ProgressCalculator() {
    }

    /**
     * Progress of one challenge on {@code day}.
     *
     * @param snapshots the challenge's snapshots, any order; only those up to {@code day} matter
     * @param today     the current day: a day that is not closed yet is {@link DeltaQuality#IN_PROGRESS} today and
     *                  {@link DeltaQuality#NOT_CLOSED} afterwards
     */
    public static DayProgress day(Challenge challenge, List<ChallengeSnapshot> snapshots, LocalDate day, LocalDate today) {
        List<ChallengeSnapshot> sorted = snapshots.stream()
            .filter(s -> !s.getProgressDate().isAfter(day))
            .sorted(Comparator.comparing(ChallengeSnapshot::getSyncedAt))
            .toList();
        List<ChallengeSnapshot> ofDay = sorted.stream().filter(s -> s.getProgressDate().equals(day)).toList();
        // the last reading of the latest earlier day
        ChallengeSnapshot previous = sorted.stream()
            .filter(s -> s.getProgressDate().isBefore(day))
            .max(LATEST_READING)
            .orElse(null);
        if (ofDay.isEmpty()) {
            return DayProgress.noData(day);
        }
        ChallengeSnapshot firstOfDay = ofDay.getFirst();
        ChallengeSnapshot end = ofDay.getLast();
        BigDecimal progress = end.getProgress();
        if (previous != null) {
            boolean includesEarlierDays = !(previous.getProgressDate().equals(day.minusDays(1)) && previous.isClosesDay());
            DeltaQuality start = includesEarlierDays ? DeltaQuality.SPANS_DAYS : DeltaQuality.COMPLETE;
            return DayProgress.of(day, end, progress.subtract(previous.getProgress()), closing(end, start, day, today),
                previous, includesEarlierDays);
        }
        if (day.equals(challenge.getStartDate())) {
            return DayProgress.of(day, end, progress, closing(end, DeltaQuality.FROM_START, day, today), null, false);
        }
        if (firstOfDay == end) {
            return DayProgress.of(day, end, null, DeltaQuality.BASELINE, null, false);
        }
        return DayProgress.of(day, end, progress.subtract(firstOfDay.getProgress()),
            closing(end, DeltaQuality.PARTIAL, day, today), firstOfDay, false);
    }

    /**
     * The quality of a day's start side, unless its last reading did not close it.
     */
    private static DeltaQuality closing(ChallengeSnapshot end, DeltaQuality quality, LocalDate day, LocalDate today) {
        if (end.isClosesDay()) {
            return quality;
        }
        return day.isBefore(today) ? DeltaQuality.NOT_CLOSED : DeltaQuality.IN_PROGRESS;
    }

    /**
     * One entry per day from the first reading to the end date or {@code today}, whichever comes first.
     */
    public static List<DayProgress> history(Challenge challenge, List<ChallengeSnapshot> snapshots, LocalDate today) {
        LocalDate first = snapshots.stream().map(ChallengeSnapshot::getProgressDate).min(Comparator.naturalOrder()).orElse(null);
        if (first == null) {
            return List.of();
        }
        LocalDate last = snapshots.stream().map(ChallengeSnapshot::getProgressDate).max(Comparator.naturalOrder()).orElseThrow();
        LocalDate until = challenge.getEndDate() != null && challenge.getEndDate().isBefore(today) ? challenge.getEndDate() : today;
        if (challenge.getState() != ChallengeState.ACTIVE && last.isBefore(until)) {
            until = last;
        }
        List<DayProgress> days = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(until); day = day.plusDays(1)) {
            days.add(day(challenge, snapshots, day, today));
        }
        return days;
    }

    public static ChallengePhase phase(Challenge challenge, LocalDate today) {
        if (challenge.getState() == ChallengeState.LEFT) {
            return ChallengePhase.LEFT;
        }
        if (challenge.getState() == ChallengeState.ENDED
            || (challenge.getEndDate() != null && today.isAfter(challenge.getEndDate()))) {
            return ChallengePhase.ENDED;
        }
        if (challenge.getStartDate() != null && today.isBefore(challenge.getStartDate())) {
            return ChallengePhase.UPCOMING;
        }
        return ChallengePhase.RUNNING;
    }

    /**
     * Required pace on {@code today}: the remaining goal over the days left including today. The weekly step
     * challenge has no pace, only a status from the owner's place.
     *
     * @param progress latest running total; {@code null} when never read
     */
    public static Pace pace(Challenge challenge, BigDecimal progress, LocalDate today) {
        if (challenge.getSource() == ChallengeSource.AD_HOC) {
            return rankingPace(challenge, today);
        }
        BigDecimal goal = challenge.getGoal();
        BigDecimal current = progress != null ? progress : BigDecimal.ZERO;
        boolean earned = challenge.getEarnedAt() != null || (goal != null && current.compareTo(goal) >= 0);
        BigDecimal remaining = goal == null ? null : goal.subtract(current).max(BigDecimal.ZERO);
        if (earned) {
            return new Pace(PaceStatus.DONE, daysLeft(challenge, today), remaining, BigDecimal.ZERO, null, null, null);
        }
        if (challenge.getKind() != ChallengeKind.CUMULATIVE || goal == null
            || challenge.getStartDate() == null || challenge.getEndDate() == null) {
            return new Pace(PaceStatus.NOT_APPLICABLE, daysLeft(challenge, today), remaining, null, null, null, null);
        }
        long totalDays = ChronoUnit.DAYS.between(challenge.getStartDate(), challenge.getEndDate()) + 1;
        BigDecimal plannedPerDay = divide(goal, totalDays);
        if (today.isAfter(challenge.getEndDate()) || challenge.getState() == ChallengeState.ENDED) {
            return new Pace(PaceStatus.MISSED, 0L, remaining, null, plannedPerDay, goal, null);
        }
        if (today.isBefore(challenge.getStartDate())) {
            return new Pace(PaceStatus.UPCOMING, totalDays, remaining, plannedPerDay, plannedPerDay, BigDecimal.ZERO,
                BigDecimal.ONE.setScale(SCALE, RoundingMode.HALF_UP));
        }
        long daysLeft = ChronoUnit.DAYS.between(today, challenge.getEndDate()) + 1;
        long elapsed = ChronoUnit.DAYS.between(challenge.getStartDate(), today);
        BigDecimal requiredPerDay = divide(remaining, daysLeft);
        BigDecimal expected = goal.multiply(BigDecimal.valueOf(elapsed)).divide(BigDecimal.valueOf(totalDays), SCALE, RoundingMode.HALF_UP);
        BigDecimal ratio = plannedPerDay.signum() == 0 ? null : requiredPerDay.divide(plannedPerDay, SCALE, RoundingMode.HALF_UP);
        PaceStatus status = current.compareTo(expected) >= 0 ? PaceStatus.ON_TRACK : PaceStatus.BEHIND;
        return new Pace(status, daysLeft, remaining, requiredPerDay, plannedPerDay, expected, ratio);
    }

    /** The place decides, never the step count: on the podium counts as on track, and as done once the week ended. */
    private static Pace rankingPace(Challenge challenge, LocalDate today) {
        return new Pace(rankingStatus(challenge, today), daysLeft(challenge, today), null, null, null, null, null);
    }

    private static PaceStatus rankingStatus(Challenge challenge, LocalDate today) {
        if (challenge.getStartDate() != null && today.isBefore(challenge.getStartDate())) {
            return PaceStatus.UPCOMING;
        }
        if (challenge.getRanking() == null) {
            return PaceStatus.NOT_APPLICABLE;
        }
        boolean onPodium = Standing.onPodium(challenge.getRanking());
        if (phase(challenge, today) == ChallengePhase.ENDED) {
            return onPodium ? PaceStatus.DONE : PaceStatus.MISSED;
        }
        return onPodium ? PaceStatus.ON_TRACK : PaceStatus.BEHIND;
    }

    /**
     * Progress as a percentage of the goal, capped at 100; {@code null} without a goal.
     */
    public static BigDecimal percent(BigDecimal goal, BigDecimal progress) {
        if (goal == null || goal.signum() <= 0 || progress == null) {
            return null;
        }
        BigDecimal value = progress.multiply(BigDecimal.valueOf(100)).divide(goal, 1, RoundingMode.HALF_UP);
        return value.min(BigDecimal.valueOf(100).setScale(1, RoundingMode.UNNECESSARY));
    }

    private static Long daysLeft(Challenge challenge, LocalDate today) {
        if (challenge.getEndDate() == null) {
            return null;
        }
        LocalDate from = challenge.getStartDate() != null && today.isBefore(challenge.getStartDate()) ? challenge.getStartDate() : today;
        return Math.max(0, ChronoUnit.DAYS.between(from, challenge.getEndDate()) + 1);
    }

    private static BigDecimal divide(BigDecimal value, long days) {
        return value.divide(BigDecimal.valueOf(days), SCALE, RoundingMode.HALF_UP);
    }
}
