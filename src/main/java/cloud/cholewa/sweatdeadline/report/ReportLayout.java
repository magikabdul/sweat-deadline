package cloud.cholewa.sweatdeadline.report;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Which sections an e-mail has and in what order; a subclass decides what each one looks like.
 */
abstract class ReportLayout {

    final void body(Report report) {
        switch (report) {
            case Report.Morning morning -> morning(morning);
            case Report.Evening evening -> evening(evening);
        }
    }

    private void morning(Report.Morning report) {
        overnight(report.earned());
        today(report.today());
        missed(report.missed());
        ranking(report.ranking());
        offers(report.offers());
        streaks(report.streaks());
    }

    private void evening(Report.Evening report) {
        earned(report.earned());
        doneToday(report.today());
        if (report.quiet()) {
            quiet();
        }
        closing(report.closing());
    }

    /** The challenges to save today and those close to done, then the count of the rest. */
    abstract void today(Report.Today today);

    /** Badges first seen earned since the evening e-mail went out; nothing when there are none. */
    abstract void overnight(List<String> earned);

    /** Challenges that ended yesterday without their goal; nothing when there are none. */
    abstract void missed(List<String> missed);

    /** The badges first seen earned since the morning e-mail, in the evening; nothing when there are none. */
    abstract void earned(List<String> earned);

    /** The progress made that day, in the evening. */
    abstract void doneToday(Report.Changes day);

    /** The evening e-mail of a day with nothing earned and nothing made. */
    abstract void quiet();

    /** The time of the figures and where the final result of the day is. */
    abstract void closing(String closing);

    /** The one line about the challenges not joined; nothing when there are none. */
    abstract void offers(String offers);

    /** The followed streaks and badges closest to their target, in one line; nothing when there are none. */
    abstract void streaks(List<Report.Streak> streaks);

    /** The weekly step ranking; nothing when there is nothing to report about it. */
    abstract void ranking(List<Report.Ranking> ranking);

    /** What is left of the morning plan, counted: "Na dobrej drodze: 2. Poza zasięgiem: 5."; null when nothing. */
    static String tally(Report.Today today) {
        return Stream.of(
                today.onTrack() > 0 ? "Na dobrej drodze: " + today.onTrack() + "." : null,
                today.lost() > 0 ? "Poza zasięgiem: " + today.lost() + " (lista w aplikacji)." : null)
            .filter(Objects::nonNull)
            .reduce((first, second) -> first + " " + second)
            .orElse(null);
    }
}
