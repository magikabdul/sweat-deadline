package cloud.cholewa.sweatdeadline.garmin;

/**
 * What the owner has to know about a failing Garmin source: whether they must act, wait or the code must change.
 */
public enum GarminProblem {
    /** The owner has to log in again with tools/garmin-login. */
    LOGIN,
    /** Garmin refuses or does not answer for now; the application keeps trying on its own. */
    REFUSED,
    /** Garmin's answer changed in a way the application cannot read; only a code fix helps. */
    CHANGED
}
