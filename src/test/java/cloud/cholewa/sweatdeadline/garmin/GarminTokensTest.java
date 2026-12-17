package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.support.GarminSamples;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GarminTokensTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void readsTheExpiryOfTheAccessToken() {
        Instant exp = Instant.parse("2026-12-11T05:00:00Z");
        GarminTokens tokens = new GarminTokens(GarminSamples.jwt(exp, "a"), "r", "c");

        assertThat(tokens.accessTokenExpiry(mapper)).contains(exp);
        assertThat(new GarminTokens("opaque", "r", "c").accessTokenExpiry(mapper)).isEmpty();
        assertThat(new GarminTokens("a.!!!.c", "r", "c").accessTokenExpiry(mapper)).isEmpty();
    }

    @Test
    void parsesTheFileOfTheLoginToolAndNeverPrintsIt() {
        GarminTokens tokens = mapper.readValue(GarminSamples.tokenFile("access-value", "refresh-value"), GarminTokens.class);

        assertThat(tokens.isComplete()).isTrue();
        assertThat(tokens.clientId()).isEqualTo(GarminSamples.CLIENT_ID);
        assertThat(tokens.toString()).doesNotContain("access-value", "refresh-value");
        assertThat(tokens.refreshTokenFingerprint()).hasSize(64).doesNotContain("refresh-value");
        assertThat(new GarminTokens("a", " ", "c").isComplete()).isFalse();
    }

    @Test
    void rotationKeepsTheRefreshTokenWhenGarminSendsNone() {
        GarminTokens tokens = new GarminTokens("a1", "r1", "c");

        assertThat(tokens.withRotated("a2", null)).isEqualTo(new GarminTokens("a2", "r1", "c"));
        assertThat(tokens.withRotated("a2", "r2")).isEqualTo(new GarminTokens("a2", "r2", "c"));
    }

    @Test
    void theTokenResponseNeverPrintsTokens() {
        GarminAuthClient.TokenResponse response = new GarminAuthClient.TokenResponse("access-value", "refresh-value", 1L, 2L);

        assertThat(response.toString()).doesNotContain("access-value", "refresh-value");
        assertThat(new GarminConnection(GarminConnection.State.READY, null, null, null, null).loginNeeded()).isFalse();
        assertThat(GarminTokenService.describe(null)).contains("tools/garmin-login");
        assertThat(GarminTokenService.describe("OTHER")).contains("OTHER");
    }
}
