package cloud.cholewa.sweatdeadline.report;

/**
 * What asked for the report.
 */
public enum ReportTrigger {
    SCHEDULED,
    MANUAL,
    /** An automatic attempt after a failed one. */
    RETRY
}
