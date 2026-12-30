package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import java.time.Instant;
import java.util.List;
import lombok.Builder;

/**
 * Everything the composer reads, gathered once for one report.
 *
 * @param day            the changes of the day the report sums up: yesterday for the morning e-mail, today for the
 *                       evening one
 * @param current        the challenges as they stand now
 * @param sync           the state of the synchronisation
 * @param endedWeeks     weekly step challenges that have ended
 * @param available      Garmin challenges not joined and not hidden
 * @param followed       the followed streaks and badges closest to their target
 * @param earnedBadges   the followed badges earned yesterday or today
 * @param eveningSentAt  when the evening e-mail of the day before went out; null when it did not
 */
@Builder(toBuilder = true)
record ReportSources(
    DayChanges day,
    List<ChallengeView> current,
    SyncState sync,
    List<ChallengeView> endedWeeks,
    List<AvailableView> available,
    List<BadgeView> followed,
    List<BadgeView> earnedBadges,
    Instant eveningSentAt
) {

    ReportSources {
        current = current == null ? List.of() : current;
        endedWeeks = endedWeeks == null ? List.of() : endedWeeks;
        available = available == null ? List.of() : available;
        followed = followed == null ? List.of() : followed;
        earnedBadges = earnedBadges == null ? List.of() : earnedBadges;
    }
}
