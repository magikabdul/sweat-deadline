package cloud.cholewa.sweatdeadline.garmin;

import java.util.Arrays;
import java.util.Optional;

/**
 * Why Garmin could not be read. The values are stored in {@code sync_run.error_code} and shown by the API.
 */
public enum GarminFailure {

    /** {@code GARMIN_TOKEN_ENCRYPTION_KEY} is missing or invalid. */
    NOT_CONFIGURED(true),
    /** No tokens in the database and none to bootstrap from: run tools/garmin-login. */
    NO_TOKENS(true),
    /** Garmin refused the refresh token or the fresh access token: run tools/garmin-login again. */
    LOGIN_REQUIRED(true),
    /** HTTP 403: Garmin blocked the client. */
    FORBIDDEN(true),
    /** HTTP 429: too many requests. */
    RATE_LIMITED(true),
    /** HTTP 404 of a single-challenge read. */
    NOT_FOUND(false),
    /** Network error, timeout or HTTP 5xx. */
    UNAVAILABLE(false),
    /** A response that could not be read: Garmin changed the endpoint. */
    BAD_RESPONSE(false);

    private final boolean stopsSynchronisation;

    GarminFailure(boolean stopsSynchronisation) {
        this.stopsSynchronisation = stopsSynchronisation;
    }

    /**
     * Whether further requests in the same synchronisation are pointless or harmful (no retry loops on 403/429).
     */
    public boolean stopsSynchronisation() {
        return stopsSynchronisation;
    }

    /** What this failure means for the owner (the health warning). */
    public GarminProblem problem() {
        return switch (this) {
            case NOT_CONFIGURED, NO_TOKENS, LOGIN_REQUIRED -> GarminProblem.LOGIN;
            case FORBIDDEN, RATE_LIMITED, UNAVAILABLE -> GarminProblem.REFUSED;
            case NOT_FOUND, BAD_RESPONSE -> GarminProblem.CHANGED;
        };
    }

    /** The failure stored under {@code name}; empty for null and for codes that are not Garmin's (INTERNAL). */
    public static Optional<GarminFailure> parse(String name) {
        return Arrays.stream(values()).filter(failure -> failure.name().equals(name)).findFirst();
    }
}
