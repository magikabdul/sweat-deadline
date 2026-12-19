package cloud.cholewa.sweatdeadline.report;

import java.time.LocalDate;
import java.util.List;

/**
 * The content of one morning e-mail, already in words; the layouts only arrange it.
 *
 * @param date     the day of the report
 * @param stale    Garmin was not read that day, so the figures are older
 * @param warnings what the reader has to know before trusting or acting on the figures
 */
public record Report(LocalDate date, boolean stale, List<String> warnings, Yesterday yesterday, Today today) {

    /**
     * @param progressed challenges with a change to show
     * @param unchanged  number of challenges with exactly no progress that day
     * @param incomplete challenges with no progress in an incomplete reading, so not known to be zero
     * @param unknown    challenges without a reading that day
     * @param baseline   challenges read for the first time, without a day's figure
     * @param missed     challenges that ended that day without their goal
     */
    public record Yesterday(
        LocalDate date,
        List<Line> progressed,
        int unchanged,
        List<String> incomplete,
        List<String> unknown,
        List<String> baseline,
        List<String> joined,
        List<String> earned,
        List<String> missed
    ) {
    }

    /**
     * @param behind      challenges to catch up, most at risk first
     * @param onTrack     the others that are running with a pace
     * @param done        number of current challenges already finished
     * @param upcoming    number of challenges not started yet
     * @param withoutPace number of running challenges that have no measurable pace
     */
    public record Today(List<Card> behind, List<Row> onTrack, int done, int upcoming, int withoutPace) {
    }

    /** One challenge's change yesterday; {@code note} qualifies a figure that is not exactly that day's. */
    public record Line(String icon, String name, String amount, String note) {
    }

    /**
     * A challenge to catch up. {@code percent} and {@code expectedPercent} are whole percentages of the goal.
     */
    public record Card(
        String icon,
        String name,
        int percent,
        int expectedPercent,
        String progress,
        String requiredToday,
        String remaining
    ) {
    }

    /** A challenge in the short list. */
    public record Row(String icon, String name, int percent, String requiredToday) {
    }
}
