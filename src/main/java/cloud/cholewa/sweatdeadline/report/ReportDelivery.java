package cloud.cholewa.sweatdeadline.report;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/**
 * The delivery of one day's report of one kind.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
@Table("report_dispatch")
public class ReportDelivery {

    @Id
    @JsonIgnore
    private Long id;
    private LocalDate reportDate;
    private ReportKind kind;
    private DeliveryStatus status;
    private ReportTrigger trigger;
    private Instant attemptedAt;
    private Instant sentAt;
    /** Whether Garmin had not been read in time, so the e-mail showed older data. */
    private Boolean stale;
    private ReportError errorCode;
    /** How many times sending was tried. */
    private int attempts;
}
