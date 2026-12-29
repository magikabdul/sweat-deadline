package cloud.cholewa.sweatdeadline.challenge;

/**
 * Outcome of the finish forecast (docs/domain/challenges.md, "Finish forecast").
 */
public enum ForecastStatus {
    /** At the recent pace the goal is reached on or before the end date. */
    ON_TIME(false),
    /** At the recent pace the goal is reached after the end date. */
    LATE(true),
    /** Behind, but what is left fits one typical active day of the owner: one session is enough, so not at risk. */
    WITHIN_REACH(false),
    /** The pace needed from now on is more than the owner has shown they can repeat: practically lost, not flagged. */
    UNREALISTIC(false),
    /** No progress in the recent days, so there is no finish date. */
    NO_PROGRESS(true),
    /** Too few measured days to tell. */
    TOO_FEW_DAYS(false);

    private final boolean atRisk;

    ForecastStatus(boolean atRisk) {
        this.atRisk = atRisk;
    }

    /** Whether the challenge is flagged as at risk. */
    public boolean atRisk() {
        return atRisk;
    }
}
