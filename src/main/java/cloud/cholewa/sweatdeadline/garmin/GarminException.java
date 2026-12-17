package cloud.cholewa.sweatdeadline.garmin;

import lombok.Getter;

/**
 * A failed Garmin call. The message is safe to log and store: it never holds a token or a response body.
 */
@Getter
public class GarminException extends RuntimeException {

    private final GarminFailure failure;

    public GarminException(GarminFailure failure, String message) {
        super(message);
        this.failure = failure;
    }
}
