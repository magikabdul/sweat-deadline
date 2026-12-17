package cloud.cholewa.sweatdeadline.garmin;

import java.time.Instant;

/**
 * What the application knows about its Garmin token chain, without the tokens.
 *
 * @param state            whether Garmin can be read
 * @param reason           why not, in plain words; {@code null} when {@link State#READY}
 * @param accessExpiresAt  expiry of the current access token
 * @param refreshExpiresAt expiry of the refresh token, known after the first refresh
 * @param refreshedAt      last successful refresh
 */
public record GarminConnection(
    State state,
    String reason,
    Instant accessExpiresAt,
    Instant refreshExpiresAt,
    Instant refreshedAt
) {

    public enum State {
        /** Tokens are stored and were not refused. */
        READY,
        /** The encryption key is missing or invalid. */
        NOT_CONFIGURED,
        /** No tokens yet: run tools/garmin-login and hand the file over. */
        NO_TOKENS,
        /** Garmin refused the token chain: run tools/garmin-login again. */
        LOGIN_REQUIRED
    }

    /**
     * Whether the owner has to log in to Garmin again with tools/garmin-login.
     */
    public boolean loginNeeded() {
        return state == State.NO_TOKENS || state == State.LOGIN_REQUIRED;
    }

    static GarminConnection of(State state, String reason) {
        return new GarminConnection(state, reason, null, null, null);
    }
}
