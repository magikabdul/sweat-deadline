package cloud.cholewa.sweatdeadline.report;

import java.time.LocalDate;

/**
 * Which of the day's e-mails.
 */
public enum ReportKind {
    /** Yesterday's progress and today's plan. */
    MORNING {
        @Override
        LocalDate summarised(LocalDate date) {
            return date.minusDays(1);
        }
    },
    /** What was done today and what is at risk tomorrow. */
    EVENING {
        @Override
        LocalDate summarised(LocalDate date) {
            return date;
        }
    };

    /** The day whose changes the report of {@code date} sums up. */
    abstract LocalDate summarised(LocalDate date);
}
