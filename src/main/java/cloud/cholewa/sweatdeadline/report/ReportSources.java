package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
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
 * @param newlyEarned    the challenges and followed badges the application first saw earned since the previous e-mail
 *                       went out, by title
 */
@Builder(toBuilder = true)
record ReportSources(
    DayChanges day,
    List<ChallengeView> current,
    SyncState sync,
    List<ChallengeView> endedWeeks,
    List<AvailableView> available,
    List<BadgeView> followed,
    List<String> newlyEarned
) {

    ReportSources {
        current = current == null ? List.of() : current;
        endedWeeks = endedWeeks == null ? List.of() : endedWeeks;
        available = available == null ? List.of() : available;
        followed = followed == null ? List.of() : followed;
        newlyEarned = newlyEarned == null ? List.of() : newlyEarned;
    }
}
