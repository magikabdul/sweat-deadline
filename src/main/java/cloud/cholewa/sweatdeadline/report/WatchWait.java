package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.WatchMonitor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Holds a scheduled e-mail back until the watch has uploaded recently, for at most {@code watch-wait} (15 minutes for the evening e-mail)
 * (docs/reports/morning-email.md, "Waiting for the watch").
 */
@Slf4j
@Component
@RequiredArgsConstructor
class WatchWait {

    private final WatchMonitor watch;
    private final ReportProperties properties;
    private final Clock clock;

    /**
     * Completes with the last upload as soon as it is recent enough, when it cannot be read, or when the wait is
     * over; an empty value when it is not known.
     */
    Mono<Optional<Instant>> await(ReportKind kind) {
        return Mono.defer(() -> poll(kind, clock.instant().minus(properties.watchMaxAge(kind))));
    }

    private Mono<Optional<Instant>> poll(ReportKind kind, Instant freshFrom) {
        return Flux.interval(Duration.ZERO, properties.watchPoll())
            .onBackpressureDrop()
            .concatMap(tick -> lastUpload(), 1)
            .takeUntil(upload -> fresh(upload, freshFrom))
            .take(properties.watchWait(kind))
            .takeLast(1)
            .next()
            .defaultIfEmpty(Optional.empty())
            .doOnNext(upload -> report(upload, freshFrom));
    }

    private Mono<Optional<Instant>> lastUpload() {
        return watch.lastUpload().map(Optional::of).defaultIfEmpty(Optional.empty());
    }

    private static boolean fresh(Optional<Instant> upload, Instant freshFrom) {
        return upload.isEmpty() || !upload.get().isBefore(freshFrom);
    }

    private static void report(Optional<Instant> upload, Instant freshFrom) {
        if (!fresh(upload, freshFrom)) {
            log.warn("The watch has not uploaded since {}; the e-mail goes out without newer data", upload.orElseThrow());
        }
    }
}
