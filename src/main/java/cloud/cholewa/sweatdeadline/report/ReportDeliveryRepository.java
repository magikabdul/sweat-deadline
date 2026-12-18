package cloud.cholewa.sweatdeadline.report;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ReportDeliveryRepository extends ReactiveCrudRepository<ReportDelivery, LocalDate> {

    Mono<ReportDelivery> findFirstByOrderByReportDateDesc();

    Flux<ReportDelivery> findByStatusAndAttemptedAtLessThan(DeliveryStatus status, Instant before);

    /**
     * Takes the day for one attempt, atomically: 1 when the day had no delivery, or a failed one attempted no later
     * than {@code retryBefore}; 0 otherwise.
     */
    @Modifying
    @Query("""
        INSERT INTO report_delivery (report_date, status, trigger, attempted_at)
        VALUES (:date, 'SENDING', :trigger, :now)
        ON CONFLICT (report_date) DO UPDATE
        SET status = 'SENDING', trigger = :trigger, attempted_at = :now, stale = NULL, error_code = NULL
        WHERE report_delivery.status = 'FAILED' AND report_delivery.attempted_at <= :retryBefore
        """)
    Mono<Long> claim(LocalDate date, String trigger, Instant now, Instant retryBefore);
}
