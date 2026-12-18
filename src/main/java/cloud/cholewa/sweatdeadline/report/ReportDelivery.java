package cloud.cholewa.sweatdeadline.report;

import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * The delivery of one day's report.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("report_delivery")
public class ReportDelivery {

    @Id
    private LocalDate reportDate;
    private DeliveryStatus status;
    private ReportTrigger trigger;
    private Instant attemptedAt;
    private Instant sentAt;
    /** Whether Garmin had not been read that day, so the e-mail showed older data. */
    private Boolean stale;
    private ReportError errorCode;
}
