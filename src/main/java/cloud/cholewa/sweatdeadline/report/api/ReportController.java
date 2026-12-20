package cloud.cholewa.sweatdeadline.report.api;

import cloud.cholewa.sweatdeadline.report.ReportDelivery;
import cloud.cholewa.sweatdeadline.report.ReportKind;
import cloud.cholewa.sweatdeadline.report.ReportRejectedException;
import cloud.cholewa.sweatdeadline.report.ReportService;
import cloud.cholewa.sweatdeadline.report.ReportTrigger;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * State of the morning and evening e-mails and sending today's on demand (docs/api/rest.md).
 */
@RestController
@RequestMapping("/api/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reports;
    private final Clock clock;

    /** The latest delivery of each kind; 404 before the first one. */
    @GetMapping
    public Mono<ResponseEntity<ReportState>> last() {
        return Mono.zip(latest(ReportKind.MORNING), latest(ReportKind.EVENING))
            .map(t -> ReportState.of(t.getT1(), t.getT2()))
            .map(this::found);
    }

    /**
     * Sends today's report of that kind unless it was sent already: 200 with the delivery, sent or failed; 409 when
     * already sent or being sent; 429 shortly after a failed attempt.
     */
    @PostMapping
    public Mono<ResponseEntity<ReportDelivery>> send(@RequestParam(defaultValue = "MORNING") ReportKind kind) {
        return reports.send(kind, ReportTrigger.MANUAL).map(ResponseEntity::ok);
    }

    private Mono<Optional<ReportDelivery>> latest(ReportKind kind) {
        return reports.last(kind).map(Optional::of).defaultIfEmpty(Optional.empty());
    }

    private ResponseEntity<ReportState> found(ReportState state) {
        return state.empty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(state);
    }

    @ExceptionHandler(ReportRejectedException.class)
    public Mono<ResponseEntity<ProblemDetail>> rejected(ReportRejectedException e) {
        return Mono.fromSupplier(() -> problem(e));
    }

    private ResponseEntity<ProblemDetail> problem(ReportRejectedException e) {
        if (e.getNotBefore() == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage()));
        }
        long seconds = Math.max(1, Duration.between(clock.instant(), e.getNotBefore()).toSeconds());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
            .body(ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage()));
    }
}
