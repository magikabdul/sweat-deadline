package cloud.cholewa.sweatdeadline.garmin;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * Temporary, read-only diagnostic of 0.12.1: once after the start-up, it asks the badge endpoints with the
 * application's own token and logs the outcome (status, number of entries, field names), never a value. It answers
 * whether the token may read them (docs/garmin/integration.md, "Badges that are not challenges"). It writes nothing
 * and never changes the connection state.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "sweat-deadline.garmin.badge-probe", havingValue = "true")
@RequiredArgsConstructor
class GarminBadgeProbe {

    private static final Duration START_DELAY = Duration.ofMinutes(2);
    private static final String BADGE_ID = "badgeId";
    private static final String TYPE_IDS = "badgeTypeIds";
    private static final int REPEATABLE = 3;

    private final GarminChallengeClient garmin;

    @EventListener(ApplicationReadyEvent.class)
    void onStartup() {
        Mono.delay(START_DELAY)
            .then(run())
            .subscribe(done -> log.info("Badge probe finished"), error -> log.warn("Badge probe stopped: {}", error.toString()));
    }

    Mono<Void> run() {
        return report("available", garmin.availableBadges())
            .then(report("earned", garmin.earnedBadges()))
            .flatMap(this::detail)
            .then();
    }

    private Mono<List<Map<String, Object>>> report(String name, Mono<List<Map<String, Object>>> read) {
        return read
            .doOnNext(badges -> log.info("Badge probe {}: HTTP 200, {} entries, fields {}", name, badges.size(), fields(badges)))
            .onErrorResume(GarminException.class, e -> failed(name, e));
    }

    private Mono<List<Map<String, Object>>> failed(String name, GarminException e) {
        log.warn("Badge probe {}: {} ({})", name, e.getMessage(), e.getFailure());
        return Mono.just(List.of());
    }

    private Mono<Void> detail(List<Map<String, Object>> earned) {
        return pick(earned)
            .map(this::readDetail)
            .orElseGet(Mono::empty);
    }

    private Mono<Void> readDetail(Map<String, Object> badge) {
        return garmin.badgeDetail(((Number) badge.get(BADGE_ID)).longValue())
            .doOnNext(detail -> log.info("Badge probe detail: HTTP 200, repeatable {}, fields {}, progress present {}",
                repeatable(badge), new TreeSet<>(detail.keySet()), detail.get("badgeProgressValue") != null))
            .onErrorResume(GarminException.class, this::detailFailed)
            .then();
    }

    private Mono<Map<String, Object>> detailFailed(GarminException e) {
        log.warn("Badge probe detail: {} ({})", e.getMessage(), e.getFailure());
        return Mono.empty();
    }

    /** A repeatable badge when there is one, else the first with an id. */
    static Optional<Map<String, Object>> pick(List<Map<String, Object>> badges) {
        List<Map<String, Object>> withId = badges.stream().filter(b -> b.get(BADGE_ID) instanceof Number).toList();
        return withId.stream().filter(GarminBadgeProbe::repeatable).findFirst()
            .or(() -> withId.stream().findFirst());
    }

    private static boolean repeatable(Map<String, Object> badge) {
        return badge.get(TYPE_IDS) instanceof List<?> types && types.stream()
            .anyMatch(type -> type instanceof Number number && number.intValue() == REPEATABLE);
    }

    private static TreeSet<String> fields(List<Map<String, Object>> badges) {
        return badges.stream().findFirst().map(b -> new TreeSet<>(b.keySet())).orElseGet(TreeSet::new);
    }
}
