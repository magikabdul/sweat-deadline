package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import lombok.Getter;

/**
 * A synchronisation was not started: one is running, or the previous one started too recently.
 */
@Getter
public class SyncRejectedException extends RuntimeException {

    /** Earliest time a new synchronisation is accepted; {@code null} while one is running. */
    private final transient Instant notBefore;

    private SyncRejectedException(String message, Instant notBefore) {
        super(message);
        this.notBefore = notBefore;
    }

    static SyncRejectedException inProgress() {
        return new SyncRejectedException("A synchronisation is already running", null);
    }

    static SyncRejectedException tooSoon(Instant notBefore) {
        return new SyncRejectedException("The previous synchronisation started too recently; try again after " + notBefore,
            notBefore);
    }
}
