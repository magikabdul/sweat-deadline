package cloud.cholewa.sweatdeadline.challenge;

import java.time.LocalDate;
import java.util.List;

/**
 * What changed on one day (docs/domain/challenges.md, "Daily delta").
 *
 * @param challenges every challenge running that day with its progress; a missing reading shows as
 *                   {@link DeltaQuality#NO_DATA}, never as zero
 * @param joined     challenges first seen joined that day
 * @param earned     challenges whose goal was reached that day
 * @param ended      challenges whose last day it was
 * @param syncRuns   synchronisations started that day, failed ones included
 */
public record DayChanges(
    LocalDate date,
    List<Entry> challenges,
    List<ChallengeView> joined,
    List<ChallengeView> earned,
    List<ChallengeView> ended,
    List<SyncRunView> syncRuns
) {

    /**
     * One challenge on that day. {@code challenge} carries today's state and pace.
     */
    public record Entry(ChallengeView challenge, DayProgress progress) {
    }
}
