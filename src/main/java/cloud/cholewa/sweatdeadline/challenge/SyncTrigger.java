package cloud.cholewa.sweatdeadline.challenge;

/**
 * What started a synchronisation.
 */
public enum SyncTrigger {
    SCHEDULED,
    STARTUP,
    MANUAL,
    /** The automatic refresh: a new watch upload, or the hourly safety run. */
    AUTOMATIC
}
