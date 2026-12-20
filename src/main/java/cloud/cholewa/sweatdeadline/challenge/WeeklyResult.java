package cloud.cholewa.sweatdeadline.challenge;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * When the weekly step ranking is final (docs/domain/challenges.md, "Final result"). Garmin goes on collecting the
 * steps of an ended week until about noon of the next day and only then settles the places.
 */
public final class WeeklyResult {

    /** Days after the week's last one during which the result is still read, and shown in the e-mails. */
    static final int WAIT_DAYS = 3;

    private WeeklyResult() {
    }

    /** An ended week whose final place is still to be read. */
    static boolean awaited(Challenge challenge, LocalDate today) {
        return challenge.getSource() == ChallengeSource.AD_HOC
            && challenge.getState() != ChallengeState.LEFT
            && challenge.getRankingFinalAt() == null
            && recentlyEnded(challenge.getEndDate(), today);
    }

    static boolean recentlyEnded(LocalDate end, LocalDate today) {
        return end != null && end.isBefore(today) && !end.isBefore(today.minusDays(WAIT_DAYS));
    }

    /** Whether a place read {@code now} is the final one of the week that ended with {@code end}. */
    static boolean settled(LocalDate end, LocalDateTime now, LocalTime settledAt) {
        return end != null && !now.isBefore(end.plusDays(1).atTime(settledAt));
    }
}
