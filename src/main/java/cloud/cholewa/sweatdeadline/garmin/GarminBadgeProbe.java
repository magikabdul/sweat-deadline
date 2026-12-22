package cloud.cholewa.sweatdeadline.garmin;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Stream;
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
 * and never changes the connection state. Each step is independent: whatever fails in one is logged (the class of the
 * error, never a body) and the next one is still asked, so a single deployment answers all three questions.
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
            .subscribe(done -> log.info("Badge probe finished"), error -> log.warn("Badge probe stopped: {}", describe(error)));
    }

    Mono<Void> run() {
        return report("available", garmin.availableBadges())
            .flatMap(this::afterAvailable)
            .flatMap(this::detail)
            .then();
    }

    private Mono<Reads> afterAvailable(List<Map<String, Object>> available) {
        return report("earned", garmin.earnedBadges())
            .map(earned -> new Reads(available, earned));
    }

    private Mono<List<Map<String, Object>>> report(String name, Mono<List<Map<String, Object>>> read) {
        return read
            .doOnNext(badges -> log.info("Badge probe {}: HTTP 200, {} entries, fields {}", name, badges.size(), fields(badges)))
            .onErrorResume(error -> failed(name, error));
    }

    private Mono<List<Map<String, Object>>> failed(String name, Throwable error) {
        log.warn("Badge probe {}: {}", name, describe(error));
        return Mono.just(List.of());
    }

    /** The detail of a repeatable earned badge; of any badge of either list when none is, so the endpoint is tested. */
    private Mono<Void> detail(Reads reads) {
        return pick(reads.all())
            .map(this::readDetail)
            .orElseGet(Mono::empty);
    }

    private Mono<Void> readDetail(Map<String, Object> badge) {
        return garmin.badgeDetail(((Number) badge.get(BADGE_ID)).longValue())
            .doOnNext(detail -> log.info("Badge probe detail: HTTP 200, repeatable {}, fields {}, progress present {}",
                repeatable(badge), new TreeSet<>(detail.keySet()), detail.get("badgeProgressValue") != null))
            .onErrorResume(this::detailFailed)
            .then();
    }

    private Mono<Map<String, Object>> detailFailed(Throwable error) {
        log.warn("Badge probe detail: {}", describe(error));
        return Mono.empty();
    }

    private static String describe(Throwable error) {
        return error instanceof GarminException garminError
            ? garminError.getMessage() + " (" + garminError.getFailure() + ")"
            : error.getClass().getName();
    }

    /** A repeatable badge when there is one, else the first with an id. */
    static Optional<Map<String, Object>> pick(List<Map<String, Object>> badges) {
        List<Map<String, Object>> withId = badges.stream().filter(GarminBadgeProbe::hasId).toList();
        return Stream.concat(withId.stream().filter(GarminBadgeProbe::repeatable), withId.stream()).findFirst();
    }

    private static boolean hasId(Map<String, Object> badge) {
        return badge.get(BADGE_ID) instanceof Number;
    }

    private static boolean repeatable(Map<String, Object> badge) {
        return badge.get(TYPE_IDS) instanceof List<?> types && types.stream().anyMatch(GarminBadgeProbe::isRepeatableType);
    }

    private static boolean isRepeatableType(Object type) {
        return type instanceof Number number && number.intValue() == REPEATABLE;
    }

    private static TreeSet<String> fields(List<Map<String, Object>> badges) {
        return badges.stream().findFirst().map(GarminBadgeProbe::sortedFields).orElseGet(TreeSet::new);
    }

    private static TreeSet<String> sortedFields(Map<String, Object> badge) {
        return new TreeSet<>(badge.keySet());
    }

    private record Reads(List<Map<String, Object>> available, List<Map<String, Object>> earned) {

        List<Map<String, Object>> all() {
            return Stream.concat(earned.stream(), available.stream()).toList();
        }
    }
}
