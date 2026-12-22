package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminChallengeClient;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.model.GarminBadge;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * The synchronisation's part that reads the badge lists (streaks and badges): at most every
 * {@code badge-progress-interval} counted from the latest attempt (failed ones too), and never after a failure that
 * makes further requests pointless. Its failure changes nothing else: the challenges are complete without it.
 *
 * <p>Requests: the list of badges not earned, the list of earned ones, and one {@code detail} for each earned badge
 * the owner follows (their lists carry no current progress).
 */
@Slf4j
@Component
@RequiredArgsConstructor
class BadgeSync {

    /** The outcomes that count as an attempt to read the lists. */
    private static final List<SourceStatus> ATTEMPTED = List.of(SourceStatus.OK, SourceStatus.FAILED);

    private final GarminChallengeClient garmin;
    private final BadgeService badges;
    private final SyncRunRepository runs;
    private final SyncProperties properties;

    /** Reads the lists when due and stores them; a failed read stores nothing. */
    Mono<BadgeRead> run(boolean furtherReadsStopped, Instant now) {
        if (furtherReadsStopped) {
            return Mono.just(BadgeRead.skipped());
        }
        return due(now).flatMap(due -> readWhenDue(due, now));
    }

    private Mono<Boolean> due(Instant now) {
        return runs.findFirstByBadgeProgressStatusInOrderByStartedAtDesc(ATTEMPTED)
            .map(last -> dueSince(last, now))
            .defaultIfEmpty(true);
    }

    private boolean dueSince(SyncRun lastRead, Instant now) {
        return !lastRead.getStartedAt().plus(properties.badgeProgressInterval()).isAfter(now);
    }

    private Mono<BadgeRead> readWhenDue(boolean due, Instant now) {
        return due ? readAndStore(now) : Mono.just(BadgeRead.notDue());
    }

    private Mono<BadgeRead> readAndStore(Instant now) {
        return garmin.availableBadges()
            .flatMap(this::withEarned)
            .flatMap(lists -> badges.store(lists, now))
            .thenReturn(BadgeRead.ok())
            .onErrorResume(GarminException.class, BadgeSync::failed)
            .onErrorResume(BadgeSync::failedInternally);
    }

    private Mono<BadgeLists> withEarned(List<GarminBadge> available) {
        return garmin.earnedBadges()
            .flatMap(earned -> withDetails(available, earned));
    }

    private Mono<BadgeLists> withDetails(List<GarminBadge> available, List<GarminBadge> earned) {
        return badges.followedEarned(earned)
            .flatMapMany(Flux::fromIterable)
            .concatMap(garmin::badgeDetail)
            .collectMap(GarminBadge::badgeId)
            .map(details -> new BadgeLists(available, earned, details))
            .doOnNext(lists -> log.info("Garmin lists {} badges not earned and {} earned, {} progress read",
                available.size(), earned.size(), lists.details().size()));
    }

    /** Whatever else went wrong (the database, an unexpected answer) ends as a recorded failure, never as a failed run. */
    private static Mono<BadgeRead> failedInternally(Throwable e) {
        log.warn("Storing the streaks and badges failed: {}", e.toString());
        return Mono.just(BadgeRead.failedInternally());
    }

    private static Mono<BadgeRead> failed(GarminException e) {
        log.warn("Reading the streaks and badges failed: {} ({})", e.getMessage(), e.getFailure());
        return Mono.just(BadgeRead.failed(e));
    }
}
