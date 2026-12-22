package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import cloud.cholewa.sweatdeadline.support.GarminStub;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/** The badge reads of the diagnostic against the stubbed Garmin: no call reaches the real one. */
class GarminBadgeClientTest {

    private static final GarminStub GARMIN = GarminStub.start();

    private final GarminTokenService tokens = mock(GarminTokenService.class);
    private GarminChallengeClient client;

    @BeforeEach
    void setUp() {
        GARMIN.reset();
        GarminProperties properties = new GarminProperties(GARMIN.baseUrl(), "http://auth", "/token", "GCM-Android-5.23",
            null, null, Duration.ofMinutes(15), Duration.ofHours(20), Duration.ofSeconds(5), 100, 10);
        when(tokens.accessToken()).thenReturn(Mono.just("access"));
        client = new GarminChallengeClient(WebClient.builder(), tokens, properties);
    }

    @Test
    void readsTheThreeBadgeEndpointsWithTheBearerToken() {
        GARMIN.respond(GarminChallengeClient.BADGES_AVAILABLE, 200, "[{\"badgeId\":1}]");
        GARMIN.respond(GarminChallengeClient.BADGES_EARNED, 200, "[{\"badgeId\":2},{\"badgeId\":3}]");
        GARMIN.respond("/badge-service/badge/detail/v3/2", 200, "{\"badgeId\":2,\"badgeProgressValue\":3}");

        assertThat(client.availableBadges().block()).hasSize(1);
        assertThat(client.earnedBadges().block()).hasSize(2);
        assertThat(client.badgeDetail(2).block()).containsEntry("badgeId", 2);
        assertThat(GARMIN.requests()).extracting(GarminStub.Request::authorization).containsOnly("Bearer access");
        assertThat(GARMIN.requests(GarminChallengeClient.BADGES_AVAILABLE).getFirst().query())
            .contains("showExclusiveBadge=true");
        assertThat(GARMIN.requests("/badge-service/badge/detail/v3/2").getFirst().query()).contains("followingLimit=7");
    }

    @Test
    void aRefusalIsAFailureAndNeverAsksForANewLogin() {
        GARMIN.respond(GarminChallengeClient.BADGES_EARNED, 403, "{}");

        assertThatThrownBy(() -> client.earnedBadges().block())
            .isInstanceOfSatisfying(GarminException.class, e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.FORBIDDEN));
    }

    @Test
    void aRejectedTokenIsRefreshedOnceAndTheReadRepeated() {
        GARMIN.enqueue(GarminChallengeClient.BADGES_EARNED, 401, "{}");
        GARMIN.respond(GarminChallengeClient.BADGES_EARNED, 200, "[]");
        when(tokens.refreshAfterUnauthorized("access")).thenReturn(Mono.just("fresh"));

        assertThat(client.earnedBadges().block()).isEmpty();
        assertThat(GARMIN.requests().getLast().authorization()).isEqualTo("Bearer fresh");
    }

    @Test
    void aSecondRejectionIsABadResponseNotALoginRequest() {
        GARMIN.respond(GarminChallengeClient.BADGES_EARNED, 401, "{}");
        when(tokens.refreshAfterUnauthorized("access")).thenReturn(Mono.just("fresh"));

        assertThatThrownBy(() -> client.earnedBadges().block())
            .isInstanceOfSatisfying(GarminException.class, e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.BAD_RESPONSE));
    }
}
