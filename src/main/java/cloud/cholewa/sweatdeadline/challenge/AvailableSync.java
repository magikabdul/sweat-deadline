package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminChallengeClient;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * The synchronisation's part that reads the badge challenges the owner has not joined: at most every
 * {@code available-interval} counted from the latest attempt (failed ones too), and never after a failure that makes
 * further requests pointless. Its failure changes nothing else: the joined challenges are complete without it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AvailableSync {

    /** The outcomes that count as an attempt to read the list. */
    private static final List<SourceStatus> ATTEMPTED = List.of(SourceStatus.OK, SourceStatus.FAILED);

    private final GarminChallengeClient garmin;
    private final AvailableChallengeService availableChallenges;
    private final SyncRunRepository runs;
    private final SyncProperties properties;

    Mono<AvailableRead> read(boolean furtherReadsStopped, Instant now) {
        if (furtherReadsStopped) {
            return Mono.just(AvailableRead.skipped());
        }
        return due(now).flatMap(this::fetchWhenDue);
    }

    Mono<Void> store(AvailableRead read, Instant now) {
        if (read.status() != SourceStatus.OK) {
            return Mono.empty();
        }
        return availableChallenges.store(read.items(), now);
    }

    private Mono<Boolean> due(Instant now) {
        return runs.findFirstByAvailableStatusInOrderByStartedAtDesc(ATTEMPTED)
            .map(last -> dueSince(last, now))
            .defaultIfEmpty(true);
    }

    private boolean dueSince(SyncRun lastRead, Instant now) {
        return !lastRead.getStartedAt().plus(properties.availableInterval()).isAfter(now);
    }

    private Mono<AvailableRead> fetchWhenDue(boolean due) {
        return due ? fetch() : Mono.just(AvailableRead.notDue());
    }

    private Mono<AvailableRead> fetch() {
        return garmin.availableBadgeChallenges()
            .doOnNext(items -> log.info("Garmin lists {} badge challenges not joined", items.size()))
            .map(AvailableRead::ok)
            .onErrorResume(GarminException.class, AvailableSync::failed);
    }

    private static Mono<AvailableRead> failed(GarminException e) {
        log.warn("Reading the badge challenges not joined failed: {} ({})", e.getMessage(), e.getFailure());
        return Mono.just(AvailableRead.failed(e));
    }
}
