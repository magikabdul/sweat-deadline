package cloud.cholewa.sweatdeadline.report;

import java.time.Instant;
import lombok.Getter;

/**
 * Today's report is not going to be sent now: it was sent or is being sent, or a failed attempt is too recent.
 */
@Getter
public class ReportRejectedException extends RuntimeException {

    /** When another attempt is accepted; {@code null} when none will be today. */
    private final Instant notBefore;

    private ReportRejectedException(String message, Instant notBefore) {
        super(message);
        this.notBefore = notBefore;
    }

    static ReportRejectedException alreadySent() {
        return new ReportRejectedException("Today's report was already sent or is being sent", null);
    }

    static ReportRejectedException tooSoon(Instant notBefore) {
        return new ReportRejectedException("The last attempt failed a moment ago; try again later", notBefore);
    }
}
