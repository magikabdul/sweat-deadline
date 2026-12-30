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

    /**
     * What deserves attention today (docs/reports/morning-email.md).
     *
     * @param missed   challenges that ended yesterday without their goal
     * @param earned   challenges and followed badges first seen earned since the evening e-mail went out
     * @param offers   one line about the challenges not joined; null when there are none
     */
    record Morning(LocalDate date, boolean stale, List<String> warnings, String watch, List<String> missed,
                   List<String> earned, Today today, List<Ranking> ranking, String offers, List<Streak> streaks)
        implements Report {

        @Override
        public ReportKind kind() {
            return ReportKind.MORNING;
        }
    }

    /**
     * What the day brought: the badges earned and the progress made, as far as the watch had uploaded.
     *
     * @param earned  challenges and followed badges first seen earned since the morning e-mail went out
     * @param closing the closing note: the time of the figures and where the final result of the day is
     */
    record Evening(LocalDate date, boolean stale, List<String> warnings, String watch, List<String> earned,
                   Changes today, String closing) implements Report {

        @Override
        public ReportKind kind() {
            return ReportKind.EVENING;
        }

        /** Nothing earned and nothing made. */
        public boolean quiet() {
            return earned.isEmpty() && today.progressed().isEmpty();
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
     */
    record Changes(
        LocalDate date,
        List<Line> progressed,
        int unchanged,
        List<String> incomplete,
        List<String> unknown,
        List<String> baseline
    ) {
    }

    /**
     * @param behind  challenges behind plan that can still be saved with what is needed today, most at risk first
     * @param near    challenges close to done that are missing something
     * @param onTrack number of the other running challenges that are on plan
     * @param lost    number of challenges whose goal is practically out of reach (forecast "unrealistic")
     */
    record Today(List<Card> behind, List<Near> near, int onTrack, int lost) {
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

    /** A challenge close to done; {@code missing} says what is left and until when. */
    record Near(String icon, String name, int percent, String missing, Forecast forecast) {
    }

    /**
     * The finish forecast in words; {@code warn} marks a challenge flagged as at risk. Absent ({@code null}) when the
     * challenge has no forecast or too few days to make one.
     */
    record Forecast(String text, boolean warn) {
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
}
