package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface SyncRunRepository extends ReactiveCrudRepository<SyncRun, Long> {

    Mono<SyncRun> findFirstByOrderByStartedAtDesc();

    /** The latest run that read the joined badge challenges: the measure of fresh data. */
    Mono<SyncRun> findFirstByBadgeStatusOrderByStartedAtDesc(SourceStatus status);

    /** The latest run that knew when the watch had uploaded. */
    Mono<SyncRun> findFirstByWatchUploadedAtNotNullOrderByStartedAtDesc();

    Flux<SyncRun> findByStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAt(Instant from, Instant to);

    Mono<Boolean> existsByBadgeStatus(SourceStatus status);

    Mono<Boolean> existsByVirtualStatus(SourceStatus status);

    Mono<Boolean> existsByAdHocStatus(SourceStatus status);

    /** Runs left RUNNING by a stopped application. */
    Flux<SyncRun> findByStatus(SyncStatus status);
}
