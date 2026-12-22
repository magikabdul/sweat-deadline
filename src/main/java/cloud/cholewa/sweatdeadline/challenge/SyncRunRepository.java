package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import java.util.Collection;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface SyncRunRepository extends ReactiveCrudRepository<SyncRun, Long> {

    Mono<SyncRun> findFirstByOrderByStartedAtDesc();

    /** The latest run that read the joined badge challenges: the measure of fresh data. */
    Mono<SyncRun> findFirstByBadgeStatusOrderByStartedAtDesc(SourceStatus status);

    /** The latest run that read the virtual challenges. */
    Mono<SyncRun> findFirstByVirtualStatusOrderByStartedAtDesc(SourceStatus status);

    /** The latest run that read the weekly step challenge. */
    Mono<SyncRun> findFirstByAdHocStatusOrderByStartedAtDesc(SourceStatus status);

    /** The latest run that read the badge challenges not joined. */
    Mono<SyncRun> findFirstByAvailableStatusOrderByStartedAtDesc(SourceStatus status);

    Flux<SyncRun> findFirst2ByAvailableStatusNotOrderByStartedAtDesc(SourceStatus status);

    Mono<SyncRun> findFirstByAvailableStatusInOrderByStartedAtDesc(Collection<SourceStatus> statuses);

    /** The latest run that read the badge lists of the streaks and badges. */
    Mono<SyncRun> findFirstByBadgeProgressStatusOrderByStartedAtDesc(SourceStatus status);

    Flux<SyncRun> findFirst2ByBadgeProgressStatusNotOrderByStartedAtDesc(SourceStatus status);

    Mono<SyncRun> findFirstByBadgeProgressStatusInOrderByStartedAtDesc(Collection<SourceStatus> statuses);

    /** The two latest runs that attempted the badge list (not skipped), newest first. */
    Flux<SyncRun> findFirst2ByBadgeStatusNotOrderByStartedAtDesc(SourceStatus status);

    Flux<SyncRun> findFirst2ByVirtualStatusNotOrderByStartedAtDesc(SourceStatus status);

    Flux<SyncRun> findFirst2ByAdHocStatusNotOrderByStartedAtDesc(SourceStatus status);

    /** The latest run that knew when the watch had uploaded. */
    Mono<SyncRun> findFirstByWatchUploadedAtNotNullOrderByStartedAtDesc();

    Flux<SyncRun> findByStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAt(Instant from, Instant to);

    Mono<Boolean> existsByBadgeStatus(SourceStatus status);

    Mono<Boolean> existsByVirtualStatus(SourceStatus status);

    Mono<Boolean> existsByAdHocStatus(SourceStatus status);

    /** Runs left RUNNING by a stopped application. */
    Flux<SyncRun> findByStatus(SyncStatus status);
}
