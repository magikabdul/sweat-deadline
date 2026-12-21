package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminChallengeClient;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * The one light Garmin request: when the owner's watch last uploaded its data.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WatchMonitor {

    private final GarminChallengeClient garmin;
    private final GarminBackoff backoff;
    private final WatchCheckHealth health;

    /** Empty when it is not known: the check failed, is paused, or Garmin has no upload to tell of. */
    public Mono<Instant> lastUpload() {
        return Mono.defer(this::checkUnlessPaused);
    }

    private Mono<Instant> checkUnlessPaused() {
        if (backoff.checkPaused()) {
            return Mono.empty();
        }
        return garmin.lastWatchUpload()
            .doOnSuccess(this::succeeded)
            .onErrorResume(GarminException.class, this::failed);
    }

    private void succeeded(Instant uploaded) {
        backoff.checkSucceeded();
        health.succeeded();
    }

    private Mono<Instant> failed(GarminException failure) {
        log.warn("Time of the last watch upload not read: {}", failure.getMessage());
        backoff.checkFailed(failure);
        health.failed(failure.getFailure());
        return Mono.empty();
    }
}
