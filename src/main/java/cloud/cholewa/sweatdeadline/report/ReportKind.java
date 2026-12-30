package cloud.cholewa.sweatdeadline.report;

import java.time.LocalDate;

/**
 * Which of the day's e-mails.
 */
public enum ReportKind {
    /** What deserves attention today. */
    MORNING {
        @Override
        LocalDate summarised(LocalDate date) {
            return date.minusDays(1);
        }
    },
    /** The badges earned and the progress made today. */
    EVENING {
        @Override
        LocalDate summarised(LocalDate date) {
            return date;
        }
    };

    /** The day whose changes the report of {@code date} sums up. */
    abstract LocalDate summarised(LocalDate date);
}
