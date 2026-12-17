package cloud.cholewa.sweatdeadline.garmin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.support.TestKeys;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class TokenCipherTest {

    private static final String KEY = TestKeys.ENCRYPTION_KEY;

    @Test
    void encryptsWithAFreshNonceAndDecrypts() {
        TokenCipher cipher = cipher(KEY);

        byte[] first = cipher.encrypt("{\"di_token\":\"abc\"}");
        byte[] second = cipher.encrypt("{\"di_token\":\"abc\"}");

        assertThat(cipher.isConfigured()).isTrue();
        assertThat(cipher.problem()).isNull();
        assertThat(first).isNotEqualTo(second);
        assertThat(cipher.decrypt(first)).isEqualTo("{\"di_token\":\"abc\"}");
    }

    @Test
    void aTamperedOrForeignPayloadNeedsANewLogin() {
        TokenCipher cipher = cipher(KEY);
        byte[] payload = cipher.encrypt("tokens");
        payload[payload.length - 1] ^= 1;

        assertThatThrownBy(() -> cipher.decrypt(payload)).isInstanceOfSatisfying(GarminException.class,
            e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.LOGIN_REQUIRED));
        assertThatThrownBy(() -> cipher.decrypt(new byte[5])).isInstanceOf(GarminException.class);
    }

    @Test
    void aMissingOrInvalidKeyLeavesGarminNotConfigured() {
        assertThat(cipher(null).problem()).contains("not set");
        assertThat(cipher("not base64!").problem()).contains("not valid base64");
        assertThat(cipher("c2hvcnQ=").problem()).contains("32 bytes");
        assertThatThrownBy(() -> cipher("").encrypt("x")).isInstanceOfSatisfying(GarminException.class,
            e -> assertThat(e.getFailure()).isEqualTo(GarminFailure.NOT_CONFIGURED));
    }

    @Test
    void propertiesNeverPrintSecrets() {
        GarminProperties properties = properties("secret-bootstrap", KEY);

        assertThat(properties.toString()).doesNotContain("secret-bootstrap", KEY);
    }

    private static TokenCipher cipher(String key) {
        return new TokenCipher(properties(null, key));
    }

    static GarminProperties properties(String bootstrap, String key) {
        return new GarminProperties("http://api", "http://auth", "/token", "GCM-Android-5.23", bootstrap, key, Duration.ofMinutes(15),
            Duration.ofHours(20), Duration.ofSeconds(30), 100, 10);
    }
}
