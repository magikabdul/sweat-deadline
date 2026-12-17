package cloud.cholewa.sweatdeadline.challenge.api;

import cloud.cholewa.sweatdeadline.challenge.ChallengeQueryService;
import cloud.cholewa.sweatdeadline.challenge.SyncRejectedException;
import cloud.cholewa.sweatdeadline.challenge.SyncRunView;
import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Garmin connection and synchronisation state; on-demand synchronisation (docs/api/rest.md).
 */
@RestController
@RequestMapping("/api/sync")
@RequiredArgsConstructor
public class SyncController {

    private final ChallengeQueryService queries;
    private final SyncService sync;
    private final Clock clock;

    @GetMapping
    public Mono<ResponseEntity<SyncState>> state() {
        return queries.syncState().map(ResponseEntity::ok);
    }

    /**
     * Starts a synchronisation in the background: 202 with the run as started; 409 while one runs; 429 within
     * {@code sweat-deadline.sync.min-interval} of the previous one.
     */
    @PostMapping
    public Mono<ResponseEntity<SyncRunView>> start() {
        return sync.start(SyncTrigger.MANUAL)
            .map(SyncRunView::of)
            .map(SyncController::accepted);
    }

    @ExceptionHandler(SyncRejectedException.class)
    public Mono<ResponseEntity<ProblemDetail>> rejected(SyncRejectedException e) {
        return Mono.fromSupplier(() -> problem(e));
    }

    private static ResponseEntity<SyncRunView> accepted(SyncRunView run) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(run);
    }

    private ResponseEntity<ProblemDetail> problem(SyncRejectedException e) {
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
