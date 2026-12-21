package cloud.cholewa.sweatdeadline.challenge;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A challenge with its latest progress and required pace, as the UI and the e-mail report show it.
 * Values are in the base unit of {@code unit} (metres, seconds, steps, counts).
 *
 * @param progress     Garmin's running total at the latest reading; {@code null} before the first reading
 * @param progressAt   time of that reading
 * @param percent      progress as a percentage of the goal, capped at 100
 * @param goal         {@code null} for the weekly step challenge: its step count is no goal (see {@code standing})
 * @param standing     the owner's place in the weekly step ranking; {@code null} for every other challenge
 * @param joinedSeenAt when the application first saw it joined; {@code null} if it was joined before the first import
 * @param forecast     when the goal is reached at the recent pace and whether that puts the challenge at risk;
 *                     {@code null} when the challenge is not forecast (see {@link ForecastCalculator})
 */
public record ChallengeView(
    long id,
    ChallengeSource source,
    String name,
    String badgeKey,
    ChallengeKind kind,
    Integer categoryId,
    ChallengeUnit unit,
    Integer unitId,
    BigDecimal goal,
    LocalDate startDate,
    LocalDate endDate,
    ChallengeState state,
    ChallengePhase phase,
    BigDecimal progress,
    Instant progressAt,
    BigDecimal percent,
    boolean earned,
    LocalDateTime earnedAt,
    Instant joinedSeenAt,
    FinalSource finalSource,
    Pace pace,
    Standing standing,
    Forecast forecast
) {

    /**
     * @param readings the challenge's snapshots up to today, oldest first; the forecast is made from them
     */
    static ChallengeView of(Challenge challenge, List<ChallengeSnapshot> readings, LocalDate today) {
        ChallengeSnapshot latest = readings.isEmpty() ? null : readings.getLast();
        BigDecimal progress = latest != null ? latest.getProgress() : null;
        BigDecimal goal = goal(challenge);
        Pace pace = ProgressCalculator.pace(challenge, progress, today);
        return new ChallengeView(
            challenge.getId(),
            challenge.getSource(),
            challenge.getName(),
            challenge.getBadgeKey(),
            challenge.getKind(),
            challenge.getCategoryId(),
            challenge.getUnit(),
            challenge.getUnitId(),
            goal,
            challenge.getStartDate(),
            challenge.getEndDate(),
            challenge.getState(),
            ProgressCalculator.phase(challenge, today),
            progress,
            latest != null ? latest.getSyncedAt() : null,
            ProgressCalculator.percent(goal, progress),
            challenge.getEarnedAt() != null,
            challenge.getEarnedAt(),
            challenge.getJoinedSeenAt(),
            challenge.getFinalSource(),
            pace,
            Standing.of(challenge, progress),
            ForecastCalculator.of(challenge, pace, ProgressCalculator.history(challenge, readings, today), today));
    }

    private static BigDecimal goal(Challenge challenge) {
        return challenge.getSource() == ChallengeSource.AD_HOC ? null : challenge.getGoal();
    }
}
