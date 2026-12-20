package cloud.cholewa.sweatdeadline.challenge;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * One tick of the automatic refresh (docs/domain/challenges.md, "Automatic refresh"): the light watch check, and a
 * full synchronisation when the watch has uploaded since the last successful one, or when the last run is older
 * than {@code full-interval} (some challenges change without the watch).
 */
@Component
@RequiredArgsConstructor
public class SyncRefresh {

    /** The tick that is due an interval after a run may come a moment early. */
    private static final Duration EARLY_TICK = Duration.ofSeconds(30);

    private final SyncService sync;
    private final WatchMonitor watch;
    private final GarminBackoff backoff;
    private final SyncRunRepository runs;
    private final SyncProperties properties;
    private final Clock clock;

    /** Completes with the synchronisation it ran, or empty when none was due. */
    public Mono<SyncRun> tick() {
        return Mono.defer(this::checkUnlessPaused);
    }

    private Mono<SyncRun> checkUnlessPaused() {
        if (backoff.syncPaused() || sync.isRunning()) {
            return Mono.empty();
        }
        return watch.lastUpload()
            .map(Optional::of)
            .defaultIfEmpty(Optional.empty())
            .flatMap(this::synchroniseIfDue);
    }

    private Mono<SyncRun> synchroniseIfDue(Optional<Instant> upload) {
        return runs.findFirstByBadgeStatusOrderByStartedAtDesc(SourceStatus.OK)
            .map(read -> uploadedSince(upload, read))
            .defaultIfEmpty(upload.isPresent())
            .flatMap(this::orIntervalPassed)
            .filter(this::stillAllowed)
            .flatMap(due -> sync.synchronise(SyncTrigger.AUTOMATIC, upload.orElse(null)));
    }

    /** The check just made may itself have paused the synchronisations. */
    private boolean stillAllowed(boolean due) {
        return due && !backoff.syncPaused();
    }

    private static boolean uploadedSince(Optional<Instant> upload, SyncRun lastRead) {
        return upload.isPresent() && !upload.get().equals(lastRead.getWatchUploadedAt());
    }

    private Mono<Boolean> orIntervalPassed(boolean uploaded) {
        if (uploaded) {
            return Mono.just(true);
        }
        return runs.findFirstByOrderByStartedAtDesc()
            .map(this::old)
            .defaultIfEmpty(true);
    }

    private boolean old(SyncRun last) {
        return !last.getStartedAt().plus(properties.fullInterval()).minus(EARLY_TICK).isAfter(clock.instant());
    }
}
