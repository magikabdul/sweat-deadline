package cloud.cholewa.sweatdeadline.challenge;

/**
 * Outcome of reading one Garmin list within a synchronisation.
 */
public enum SourceStatus {
    OK,
    FAILED,
    /** Not attempted, because an earlier failure made further requests pointless (403, 429, login required). */
    SKIPPED
}
