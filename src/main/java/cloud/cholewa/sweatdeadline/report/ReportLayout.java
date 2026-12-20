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
        yesterday(report.yesterday());
    }

    private void evening(Report.Evening report) {
        doneToday(report.today());
        risks(report.atRisk());
        watchSync();
    }

    /** Today's plan, in the morning. */
    abstract void today(Report.Today today);

    abstract void yesterday(Report.Changes day);

    abstract void doneToday(Report.Changes day);

    abstract void risks(List<Report.Risk> risks);

    abstract void watchSync();
}
