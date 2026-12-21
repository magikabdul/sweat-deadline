package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Growing pauses of the automatic refresh: {@code backoff-initial}, doubled after every further failure up to
 * {@code backoff-max}. Two independent ones: the light watch check pauses after any failure of its own, the
 * synchronisations when Garmin refuses them (HTTP 403 or 429) or the badge challenges could not be read. Held in memory: a restart starts afresh.
 * The scheduled morning and evening synchronisations, the e-mails and the manual button are not paused.
 */
@Slf4j
@Component
public class GarminBackoff {

    private static final int MAX_DOUBLINGS = 20;

    private final Clock clock;
    private final SyncProperties properties;
    private final AtomicReference<Pause> checks = new AtomicReference<>(Pause.NONE);
    private final AtomicReference<Pause> syncs = new AtomicReference<>(Pause.NONE);

    public GarminBackoff(SyncProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public boolean checkPaused() {
        return checks.get().active(clock.instant());
    }

    public boolean syncPaused() {
        return syncs.get().active(clock.instant());
    }

    /** The later of the pauses running now. */
    public Optional<Instant> until() {
        Instant now = clock.instant();
        return Stream.of(checks.get(), syncs.get())
            .filter(pause -> pause.active(now))
            .map(Pause::until)
            .filter(Objects::nonNull)
            .max(Comparator.naturalOrder());
    }

    /** The end of the pause of the automatic synchronisations, which is what stops the hourly refresh. */
    public Optional<Instant> syncUntil() {
        Pause pause = syncs.get();
        return pause.active(clock.instant()) ? Optional.ofNullable(pause.until()) : Optional.empty();
    }

    public void checkSucceeded() {
        checks.set(Pause.NONE);
    }

    /** A 429 is about all requests, so it pauses the synchronisations too. */
    public void checkFailed(GarminException failure) {
        pause(checks, "watch check", failure.getFailure().name());
        if (failure.getFailure() == GarminFailure.RATE_LIMITED) {
            pause(syncs, "synchronisation", failure.getFailure().name());
        }
    }

    /** What a finished synchronisation says about Garmin's patience. */
    public void recordOutcome(SyncRun run) {
        if (run.getBadgeStatus() == SourceStatus.OK && !refused(run.getErrorCode())) {
            syncs.set(Pause.NONE);
            return;
        }
        // without the badge list the upload stays unseen, so every tick would run again
        pause(syncs, "synchronisation", run.getErrorCode());
    }

    private static boolean refused(String errorCode) {
        return GarminFailure.RATE_LIMITED.name().equals(errorCode) || GarminFailure.FORBIDDEN.name().equals(errorCode);
    }

    private void pause(AtomicReference<Pause> pause, String what, String reason) {
        Pause next = pause.updateAndGet(this::longer);
        log.warn("Automatic {} paused until {} after {} failure(s), the last one {}", what, next.until(),
            next.failures(), reason);
    }

    private Pause longer(Pause previous) {
        Duration wait = properties.backoffInitial().multipliedBy(1L << Math.min(previous.failures(), MAX_DOUBLINGS));
        Duration capped = wait.compareTo(properties.backoffMax()) > 0 ? properties.backoffMax() : wait;
        return new Pause(previous.failures() + 1, clock.instant().plus(capped));
    }

    private record Pause(int failures, Instant until) {

        static final Pause NONE = new Pause(0, null);

        boolean active(Instant now) {
            return until != null && until.isAfter(now);
        }
    }
}
