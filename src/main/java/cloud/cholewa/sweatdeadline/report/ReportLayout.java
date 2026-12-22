package cloud.cholewa.sweatdeadline.report;

import java.util.List;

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
        today(report.today());
        ranking(report.ranking());
        offers(report.offers());
        streaks(report.streaks());
        yesterday(report.yesterday());
    }

    private void evening(Report.Evening report) {
        doneToday(report.today());
        ranking(report.ranking());
        risks(report.atRisk());
        watchSync();
    }

    /** Today's plan, in the morning. */
    abstract void today(Report.Today today);

    abstract void yesterday(Report.Changes day);

    abstract void doneToday(Report.Changes day);

    abstract void risks(List<Report.Risk> risks);

    abstract void watchSync();

    /** Challenges not joined yet; nothing when there are none. */
    abstract void offers(Report.Offers offers);

    /** The followed streaks and badges closest to their target, in one line; nothing when there are none. */
    abstract void streaks(List<Report.Streak> streaks);

    /** The weekly step ranking; nothing when there is no such challenge. */
    abstract void ranking(List<Report.Ranking> ranking);
}
