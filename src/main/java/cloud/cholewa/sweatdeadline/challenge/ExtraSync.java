package cloud.cholewa.sweatdeadline.challenge;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * The reads that follow the challenges in a synchronisation and never fail it: the challenges not joined and the streaks
 * and badges. The badge read is left out when the earlier ones were refused.
 */
@Component
@RequiredArgsConstructor
class ExtraSync {

    private final AvailableSync availableSync;
    private final BadgeSync badgeSync;

    Mono<ExtraReads> read(boolean challengesStopped, Instant now) {
        return availableSync.read(challengesStopped, now)
            .flatMap(available -> withBadges(challengesStopped, available, now));
    }

    private Mono<ExtraReads> withBadges(boolean challengesStopped, AvailableRead available, Instant now) {
        boolean stopped = challengesStopped || new ExtraReads(available, null).stopsFurtherReads();
        return badgeSync.run(stopped, now).map(badges -> new ExtraReads(available, badges));
    }

    Mono<Void> storeAvailable(ExtraReads reads, Instant now) {
        return availableSync.store(reads.available(), now);
    }
}
