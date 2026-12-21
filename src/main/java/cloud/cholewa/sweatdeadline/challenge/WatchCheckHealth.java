package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * How the light watch check has been going (docs/domain/challenges.md, "Garmin health"): the failures in a row since
 * the last good check. Held in memory, like the pauses of {@link GarminBackoff}: a restart starts afresh and the
 * warning returns with the second failed check. A check that was paused is no attempt and never reaches this class.
 */
@Component
public class WatchCheckHealth {

    /** Failed checks in a row that make a problem; a single one is a blip. */
    static final int FAILED_CHECKS = 2;

    private final AtomicReference<Streak> streak = new AtomicReference<>(Streak.NONE);

    /** One good check ends the problem. */
    public void succeeded() {
        streak.set(Streak.NONE);
    }

    public void failed(GarminFailure failure) {
        streak.updateAndGet(previous -> new Streak(previous.failures() + 1, failure));
    }

    /** The latest failure, while at least {@value #FAILED_CHECKS} checks in a row have failed. */
    public Optional<GarminFailure> failure() {
        Streak current = streak.get();
        return current.failures() >= FAILED_CHECKS ? Optional.of(current.last()) : Optional.empty();
    }

    private record Streak(int failures, GarminFailure last) {

        static final Streak NONE = new Streak(0, null);
    }
}
