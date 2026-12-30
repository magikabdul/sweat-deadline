package cloud.cholewa.sweatdeadline.report;

import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ReportDeliveryRepository extends ReactiveCrudRepository<ReportDelivery, Long> {

    Mono<ReportDelivery> findFirstByKindOrderByReportDateDesc(ReportKind kind);

    Mono<ReportDelivery> findByReportDateAndKind(LocalDate reportDate, ReportKind kind);

    /** The latest e-mail that went out, of either kind. */
    Mono<ReportDelivery> findFirstByStatusOrderByAttemptedAtDesc(DeliveryStatus status);

    Flux<ReportDelivery> findByStatusAndAttemptedAtLessThan(DeliveryStatus status, Instant before);

    Flux<ReportDelivery> findByReportDateAndStatusAndErrorCode(LocalDate reportDate, DeliveryStatus status,
                                                              ReportError errorCode);

    /**
     * Takes the day and kind for one attempt, atomically: 1 when there was no delivery, or a failed one attempted no
     * later than {@code retryBefore}; 0 otherwise.
     */
    @Modifying
    @Query("""
        INSERT INTO report_dispatch (report_date, kind, status, trigger, attempted_at, attempts)
        VALUES (:date, :kind, 'SENDING', :trigger, :now, 1)
        ON CONFLICT (report_date, kind) DO UPDATE
        SET status = 'SENDING', trigger = :trigger, attempted_at = :now, stale = NULL, error_code = NULL,
            attempts = report_dispatch.attempts + 1
        WHERE report_dispatch.status = 'FAILED' AND report_dispatch.attempted_at <= :retryBefore
        """)
    Mono<Long> claim(LocalDate date, String kind, String trigger, Instant now, Instant retryBefore);
}
