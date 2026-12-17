package cloud.cholewa.sweatdeadline.challenge;

/**
 * How trustworthy a day's delta is (docs/domain/challenges.md, "Daily delta"). Only {@link #COMPLETE} and
 * {@link #FROM_START} are a whole day's progress.
 */
public enum DeltaQuality {
    /** Closing reading of the day minus the closing reading of the previous day. */
    COMPLETE,
    /** The challenge started that day: the delta counts from 0 to the day's closing reading. */
    FROM_START,
    /** The day is closed, but its base is not a closing reading of the previous day: the delta also holds progress of earlier day(s), since {@code baseAt}. */
    SPANS_DAYS,
    /** Today, not closed yet: progress so far, up to {@code endAt}. */
    IN_PROGRESS,
    /** A past day whose last reading came before the evening run (that run failed or was missed): progress only up to {@code endAt}; the rest is counted on a later day. */
    NOT_CLOSED,
    /** The first reading of a challenge already in progress was that day: the delta counts from it ({@code baseAt}). */
    PARTIAL,
    /** Only the first reading of a challenge already in progress: a baseline, no delta. */
    BASELINE,
    /** No reading that day (synchronisation missed or failed): unknown, never zero. */
    NO_DATA
}
