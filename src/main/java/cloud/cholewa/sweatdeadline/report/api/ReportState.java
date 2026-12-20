package cloud.cholewa.sweatdeadline.report.api;

import cloud.cholewa.sweatdeadline.report.ReportDelivery;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.Optional;

/**
 * The latest deliveries. The morning one's fields stay at the top level, as before there was an evening one.
 *
 * @param morning the latest morning delivery; {@code null} before the first one
 * @param evening the latest evening delivery; {@code null} before the first one
 */
public record ReportState(
    @JsonUnwrapped ReportDelivery morning,
    @JsonInclude(JsonInclude.Include.NON_NULL) ReportDelivery evening
) {

    static ReportState of(Optional<ReportDelivery> morning, Optional<ReportDelivery> evening) {
        return new ReportState(morning.orElse(null), evening.orElse(null));
    }

    boolean empty() {
        return morning == null && evening == null;
    }
}
