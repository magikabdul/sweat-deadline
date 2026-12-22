package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

class GarminBadgeProbeTest {

    private final GarminChallengeClient garmin = mock(GarminChallengeClient.class);
    private final GarminBadgeProbe probe = new GarminBadgeProbe(garmin);

    @Test
    void picksARepeatableBadgeBeforeTheFirstOne() {
        Map<String, Object> once = Map.of("badgeId", 1, "badgeTypeIds", List.of(1));
        Map<String, Object> repeatable = Map.of("badgeId", 2, "badgeTypeIds", List.of(3, 4));

        assertThat(GarminBadgeProbe.pick(List.of(once, repeatable))).contains(repeatable);
        assertThat(GarminBadgeProbe.pick(List.of(once))).contains(once);
        assertThat(GarminBadgeProbe.pick(List.of(Map.of("badgeKey", "x")))).isEmpty();
    }

    @Test
    void readsTheDetailOfThePickedBadge() {
        when(garmin.availableBadges()).thenReturn(Mono.just(List.of()));
        when(garmin.earnedBadges()).thenReturn(Mono.just(List.of(Map.of("badgeId", 7, "badgeTypeIds", List.of(3)))));
        when(garmin.badgeDetail(7L)).thenReturn(Mono.just(Map.of("badgeId", 7, "badgeProgressValue", 3)));

        probe.run().block();

        verify(garmin).badgeDetail(7L);
    }

    @Test
    void aRefusedReadStopsNothingAndAsksNoDetail() {
        GarminException forbidden = new GarminException(GarminFailure.FORBIDDEN, "Garmin available badges answered HTTP 403");
        when(garmin.availableBadges()).thenReturn(Mono.error(forbidden));
        when(garmin.earnedBadges()).thenReturn(Mono.error(forbidden));

        probe.run().block();

        verify(garmin, never()).badgeDetail(7L);
    }

    @Test
    void anyErrorOfOneStepStillLetsTheNextOnesRun() {
        when(garmin.availableBadges()).thenReturn(Mono.error(new IllegalStateException("not an array")));
        when(garmin.earnedBadges()).thenReturn(Mono.error(new java.util.concurrent.TimeoutException()));
        when(garmin.badgeDetail(9L)).thenReturn(Mono.just(Map.of("badgeId", 9)));

        probe.run().block();

        verify(garmin).earnedBadges();
        verify(garmin, never()).badgeDetail(7L);
    }

    @Test
    void asksTheDetailOfAnAvailableBadgeWhenNothingIsEarned() {
        when(garmin.availableBadges()).thenReturn(Mono.just(List.of(Map.of("badgeId", 9, "badgeTypeIds", List.of(1)))));
        when(garmin.earnedBadges()).thenReturn(Mono.just(List.of()));
        when(garmin.badgeDetail(9L)).thenReturn(Mono.just(Map.of("badgeId", 9)));

        probe.run().block();

        verify(garmin).badgeDetail(9L);
    }
}
