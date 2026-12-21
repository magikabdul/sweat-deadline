package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import org.junit.jupiter.api.Test;

class WatchCheckHealthTest {

    private final WatchCheckHealth health = new WatchCheckHealth();

    @Test
    void aSingleFailedCheckIsNoProblem() {
        health.failed(GarminFailure.UNAVAILABLE);

        assertThat(health.failure()).isEmpty();
    }

    @Test
    void twoFailedChecksInARowAreAProblemWithTheLatestFailure() {
        health.failed(GarminFailure.UNAVAILABLE);
        health.failed(GarminFailure.BAD_RESPONSE);

        assertThat(health.failure()).contains(GarminFailure.BAD_RESPONSE);
    }

    @Test
    void oneGoodCheckEndsTheProblemAndTheCountStartsAgain() {
        health.failed(GarminFailure.UNAVAILABLE);
        health.failed(GarminFailure.UNAVAILABLE);
        health.succeeded();
        health.failed(GarminFailure.UNAVAILABLE);

        assertThat(health.failure()).isEmpty();
    }
}
