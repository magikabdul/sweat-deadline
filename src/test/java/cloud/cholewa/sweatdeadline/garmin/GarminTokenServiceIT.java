package cloud.cholewa.sweatdeadline.garmin;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class GarminTokenServiceIT extends IntegrationTest {

    private static final String ACCESS_1 = GarminSamples.jwt(Instant.parse("2026-12-11T05:00:00Z"), "access-1");
    private static final String REFRESH_1 = "cmVmcmVzaC10b2tlbi0x";

    @Autowired
    private GarminTokenService tokens;
    @Autowired
    private GarminTokenStore store;
    @Autowired
    private TokenCipher cipher;
    @Autowired
    private GarminAuthClient authClient;
    @Autowired
    private GarminProperties properties;
    @Autowired
    private JsonMapper mapper;

    @Test
    void bootstrapTokensAreImportedOnceAndStoredEncrypted() {
        GarminConnection connection = tokens.connection().block();

        assertThat(connection.state()).isEqualTo(GarminConnection.State.READY);
        assertThat(connection.loginNeeded()).isFalse();
        assertThat(connection.accessExpiresAt()).isEqualTo(Instant.parse("2026-12-10T20:00:00Z"));
        assertThat(connection.refreshedAt()).isNull();
        GarminTokenStore.Row row = store.find().block();
        assertThat(row.origin()).isEqualTo(GarminTokenStore.TokenOrigin.BOOTSTRAP);
        String stored = new String(row.payload(), StandardCharsets.ISO_8859_1);
        assertThat(stored).doesNotContain(BOOTSTRAP_REFRESH).doesNotContain("bootstrap");
        assertThat(cipher.decrypt(row.payload())).contains(BOOTSTRAP_REFRESH);
    }

    @Test
    void aRefreshSavesTheRotatedPairBeforeItIsUsed(CapturedOutput output) {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(ACCESS_1, REFRESH_1));

        String access = tokens.accessToken().block();

        assertThat(access).isEqualTo(ACCESS_1);
        GarminTokenStore.Row row = store.find().block();
        assertThat(row.origin()).isEqualTo(GarminTokenStore.TokenOrigin.REFRESH);
        assertThat(row.refreshedAt()).isEqualTo(CLOCK.instant());
        assertThat(row.accessExpiresAt()).isEqualTo(Instant.parse("2026-12-11T05:00:00Z"));
        assertThat(row.refreshExpiresAt()).isEqualTo(CLOCK.instant().plusSeconds(2591999));
        assertThat(cipher.decrypt(row.payload())).contains(REFRESH_1).doesNotContain(BOOTSTRAP_REFRESH);
        String request = GARMIN.requests(TOKEN).getFirst().body();
        assertThat(request).contains("grant_type=refresh_token", "client_id=" + GarminSamples.CLIENT_ID);
        assertThat(GARMIN.requests(TOKEN).getFirst().authorization()).startsWith("Basic ");

        // not due again within refresh-max-age
        CLOCK.set(START.plusHours(10));
        assertThat(tokens.accessToken().block()).isEqualTo(ACCESS_1);
        assertThat(GARMIN.requests(TOKEN)).hasSize(1);

        // due when the access token is about to expire
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 5, 50));
        tokens.accessToken().block();
        assertThat(GARMIN.requests(TOKEN)).hasSize(2);
        assertThat(GARMIN.requests(TOKEN).getLast().body()).contains("refresh_token=" + REFRESH_1);

        assertThat(output.getAll()).doesNotContain(ACCESS_1, REFRESH_1, BOOTSTRAP_ACCESS, BOOTSTRAP_REFRESH);
    }

    @Test
    void aResponseWithoutANewRefreshTokenKeepsTheOldOne() {
        GARMIN.respond(TOKEN, 200, "{\"access_token\": \"" + ACCESS_1 + "\", \"expires_in\": 3600}");

        tokens.accessToken().block();

        GarminTokenStore.Row row = store.find().block();
        assertThat(cipher.decrypt(row.payload())).contains(BOOTSTRAP_REFRESH);
        assertThat(row.refreshExpiresAt()).isNull();
    }

    @Test
    void concurrentCallersShareOneRefresh() {
        GARMIN.enqueue(TOKEN, 200, GarminSamples.tokenResponse(ACCESS_1, REFRESH_1), Duration.ofMillis(500));
        tokens.connection().block();

        List<String> results = Flux.range(0, 5)
            .flatMap(i -> tokens.accessToken())
            .collectList()
            .block();

        assertThat(results).hasSize(5).containsOnly(ACCESS_1);
        assertThat(GARMIN.requests(TOKEN)).hasSize(1);
    }

    @Test
    void aRefusedRefreshNeedsANewLoginUntilADifferentBootstrapFileArrives() {
        GARMIN.respond(TOKEN, 401, "{}");

        assertThatThrownBy(() -> tokens.accessToken().block())
            .isInstanceOfSatisfying(GarminException.class,
                e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.LOGIN_REQUIRED));
        assertThat(tokens.connection().block().state()).isEqualTo(GarminConnection.State.LOGIN_REQUIRED);

        // the same bootstrap file again does not revive the refused chain
        assertThat(service(GarminSamples.tokenFile(BOOTSTRAP_ACCESS, BOOTSTRAP_REFRESH)).connection().block().state())
            .isEqualTo(GarminConnection.State.LOGIN_REQUIRED);

        // a new login replaces it
        String newAccess = GarminSamples.jwt(Instant.parse("2026-12-11T06:00:00Z"), "new-login");
        GarminConnection replaced = service(GarminSamples.tokenFile(newAccess, "bmV3LWxvZ2lu")).connection().block();
        assertThat(replaced.state()).isEqualTo(GarminConnection.State.READY);
        assertThat(cipher.decrypt(store.find().block().payload())).contains("bmV3LWxvZ2lu");
    }

    @Test
    void withoutTokensTheOwnerIsAskedToLogIn() {
        GarminTokenService empty = service("");

        GarminConnection connection = empty.connection().block();

        assertThat(connection.state()).isEqualTo(GarminConnection.State.NO_TOKENS);
        assertThat(connection.loginNeeded()).isTrue();
        assertThat(connection.reason()).contains("tools/garmin-login");
        assertThatThrownBy(() -> empty.accessToken().block())
            .isInstanceOfSatisfying(GarminException.class, e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.NO_TOKENS));
    }

    @Test
    void anInvalidBootstrapFileIsIgnoredWithoutShowingIt(CapturedOutput output) {
        GarminTokenService invalid = service("{\"di_token\": \"secret-looking-value\"}");

        assertThat(invalid.connection().block().reason()).contains("not a valid token file");
        assertThat(output.getAll()).doesNotContain("secret-looking-value");
    }

    @Test
    void aWrongKeyIsReportedButRestoringTheRightKeyRecoversTheChain() {
        tokens.connection().block();
        TokenCipher otherKey = new TokenCipher(properties("", "b3RoZXIta2V5LW90aGVyLWtleS1vdGhlci1rZXktMDA="));
        GarminTokenService wrongKey = new GarminTokenService(store, otherKey, authClient, properties, mapper, CLOCK);

        assertThatThrownBy(() -> wrongKey.accessToken().block())
            .isInstanceOfSatisfying(GarminException.class,
                e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.LOGIN_REQUIRED));
        GarminConnection reported = wrongKey.connection().block();
        assertThat(reported.state()).isEqualTo(GarminConnection.State.LOGIN_REQUIRED);
        assertThat(reported.reason()).contains("GARMIN_TOKEN_ENCRYPTION_KEY");
        assertThat(store.find().block().loginRequired()).isFalse();

        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(ACCESS_1, REFRESH_1));
        assertThat(tokens.connection().block().state()).isEqualTo(GarminConnection.State.READY);
        assertThat(tokens.accessToken().block()).isEqualTo(ACCESS_1);
    }

    @Test
    void unreadableTokensAreReplacedByANewLogin() {
        tokens.connection().block();
        TokenCipher otherKey = new TokenCipher(properties("", "b3RoZXIta2V5LW90aGVyLWtleS1vdGhlci1rZXktMDA="));
        String newAccess = GarminSamples.jwt(Instant.parse("2026-12-11T06:00:00Z"), "new-login");
        GarminTokenService newLogin = new GarminTokenService(store, otherKey, authClient,
            properties(GarminSamples.tokenFile(newAccess, "bmV3LWxvZ2lu"), "b3RoZXIta2V5LW90aGVyLWtleS1vdGhlci1rZXktMDA="),
            mapper, CLOCK);

        assertThat(newLogin.connection().block().state()).isEqualTo(GarminConnection.State.READY);
        assertThat(otherKey.decrypt(store.find().block().payload())).contains("bmV3LWxvZ2lu");
    }

    @Test
    void withoutAnEncryptionKeyGarminIsNotConfigured() {
        TokenCipher noKey = new TokenCipher(properties("", ""));
        GarminTokenService service = new GarminTokenService(store, noKey, authClient, properties, mapper, CLOCK);

        assertThat(service.connection().block().state()).isEqualTo(GarminConnection.State.NOT_CONFIGURED);
        assertThatThrownBy(() -> service.accessToken().block())
            .isInstanceOfSatisfying(GarminException.class,
                e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.NOT_CONFIGURED));
        assertThat(store.find().block()).isNull();
    }

    private GarminTokenService service(String bootstrap) {
        return new GarminTokenService(store, cipher, authClient, properties(bootstrap, ENCRYPTION_KEY), mapper, CLOCK);
    }

    private GarminProperties properties(String bootstrap, String key) {
        return new GarminProperties(properties.apiBaseUrl(), properties.authBaseUrl(), properties.userAgent(), bootstrap, key,
            properties.refreshMargin(), properties.refreshMaxAge(), properties.timeout(), properties.completedPageSize(),
            properties.completedMaxPages());
    }
}
