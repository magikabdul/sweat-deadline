package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminConnection;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.GarminTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import reactor.core.publisher.Mono;

/**
 * The scheduled synchronisations (morning, shortly before the 07:00 report; late evening, closing the day), the
 * automatic refresh in between, the
 * daily token keep-alive and the start-up synchronisation. Times are cron in {@code sweat-deadline.zone}.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "sweat-deadline.sync.scheduling-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class SyncScheduler {

    private final SyncService sync;
    private final SyncRefresh refresh;
    private final ChallengeQueryService queries;
    private final GarminTokenService tokens;
    private final SyncProperties properties;

    @Scheduled(cron = "${sweat-deadline.sync.morning-cron:0 40 6 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void morning() {
        scheduled();
    }

    @Scheduled(cron = "${sweat-deadline.sync.evening-cron:0 45 23 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void evening() {
        scheduled();
    }

    /** The watch check of the automatic refresh; the cron holds both the interval and the hours. */
    @Scheduled(cron = "${sweat-deadline.sync.refresh-cron:30 */5 6-23 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void refresh() {
        refresh.tick()
            .subscribe(
                run -> log.debug("Automatic synchronisation {} done", run.getId()),
                error -> log.warn("Automatic refresh failed: {}", message(error)));
    }

    /**
     * Refreshes the Garmin tokens when due, so the 30-day refresh window stays open.
     */
    @Scheduled(cron = "${sweat-deadline.sync.token-refresh-cron:0 15 3 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void keepTokensAlive() {
        tokens.connection()
            .filter(connection -> connection.state() == GarminConnection.State.READY)
            .flatMap(connection -> tokens.accessToken())
            .subscribe(
                token -> log.debug("Garmin token keep-alive done"),
                error -> log.warn("Garmin token keep-alive failed: {}", message(error)));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        sync.closeInterrupted()
            .then(properties.onStartup() ? startupSyncIfStale() : Mono.empty())
            .subscribe(
                run -> log.info("Start-up synchronisation {} started", run.getId()),
                error -> log.warn("Start-up synchronisation not started: {}", message(error)));
    }

    private Mono<SyncRun> startupSyncIfStale() {
        return queries.stale()
            .filter(stale -> stale)
            .flatMap(stale -> sync.start(SyncTrigger.STARTUP));
    }

    private void scheduled() {
        sync.synchroniseWhenIdle(SyncTrigger.SCHEDULED)
            .subscribe(
                run -> log.debug("Scheduled synchronisation {} done", run.getId()),
                error -> log.warn("Scheduled synchronisation not run: {}", message(error)));
    }

    private static String message(Throwable error) {
        return error instanceof GarminException || error instanceof SyncRejectedException
            ? error.getMessage()
            : error.getClass().getSimpleName() + ": " + error.getMessage();
    }
}
