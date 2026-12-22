package cloud.cholewa.sweatdeadline.report;

import java.time.LocalDate;
import java.util.List;

/**
 * The content of one e-mail, already in words; the layouts only arrange it.
 */
public sealed interface Report {

    /** The day the e-mail goes out. */
    LocalDate date();

    /** Garmin was not read in time, so the figures are older. */
    boolean stale();

    /** What the reader has to know before trusting or acting on the figures. */
    List<String> warnings();

    /** Since when the figures hold what the watch measured; null when not known. */
    String watch();

    ReportKind kind();

    /** Yesterday's progress and today's plan. */
    record Morning(LocalDate date, boolean stale, List<String> warnings, String watch, Changes yesterday, Today today,
                   List<Ranking> ranking, Offers offers, List<Streak> streaks) implements Report {

        @Override
        public ReportKind kind() {
            return ReportKind.MORNING;
        }
    }

    /**
     * What was done today and what is at risk tomorrow.
     *
     * @param atRisk challenges ending today or tomorrow, behind plan tomorrow if nothing more is done, or flagged by
     *               the finish forecast
     */
    record Evening(LocalDate date, boolean stale, List<String> warnings, String watch, Changes today, List<Risk> atRisk,
                   List<Ranking> ranking) implements Report {

        @Override
        public ReportKind kind() {
            return ReportKind.EVENING;
        }
    }

    /**
     * What changed on one day.
     *
     * @param progressed challenges with a change to show
     * @param unchanged  number of challenges with exactly no progress that day
     * @param incomplete challenges with no progress in an incomplete reading, so not known to be zero
     * @param unknown    challenges without a reading that day
     * @param baseline   challenges read for the first time, without a day's figure
     * @param missed     challenges that ended that day without their goal
     */
    record Changes(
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
     * @param lost        challenges whose goal is practically out of reach (forecast "unrealistic"): nothing to catch up
     * @param upcoming    number of challenges not started yet
     * @param withoutPace number of running challenges that have no measurable pace
     */
    record Today(List<Card> behind, List<Row> onTrack, List<Row> lost, int upcoming, int withoutPace) {
    }

    /** One challenge's change that day; {@code note} qualifies a figure that is not exactly that day's. */
    record Line(String icon, String name, String amount, String note) {
    }

    /**
     * A challenge to catch up. {@code percent} and {@code expectedPercent} are whole percentages of the goal.
     */
    record Card(
        String icon,
        String name,
        int percent,
        int expectedPercent,
        String progress,
        String requiredToday,
        String remaining,
        Forecast forecast
    ) {
    }

    /** A challenge in the short list. */
    record Row(String icon, String name, int percent, String requiredToday, Forecast forecast) {
    }

    /**
     * The finish forecast in words; {@code warn} marks a challenge flagged as at risk. Absent ({@code null}) when the
     * challenge has no forecast or too few days to make one.
     */
    record Forecast(String text, boolean warn) {
    }

    /**
     * Garmin badge challenges the owner has not joined (morning only): the ones already running first, because every
     * day of delay raises the pace needed, then the ones that start soon.
     */
    record Offers(List<Offer> running, List<Offer> upcoming) {

        boolean isEmpty() {
            return running.isEmpty() && upcoming.isEmpty();
        }
    }

    /** One challenge to join: {@code detail} is its goal and dates, {@code note} what waiting costs or when it starts. */
    record Offer(String icon, String name, String detail, String note) {
    }

    /**
     * A followed streak or badge for the one line of the morning e-mail: {@code progress} is where it stands against
     * its target, in words.
     */
    record Streak(String icon, String name, String progress) {
    }

    /** The weekly step challenge: {@code place} is the owner's place and steps, {@code gap} the way to the podium. */
    record Ranking(String icon, String name, String place, String gap) {
    }

    /**
     * A challenge at risk. {@code demand} is what it asks for next, {@code detail} what is left and until when.
     */
    record Risk(String icon, String name, int percent, String demand, String detail, Forecast forecast) {
    }
}
