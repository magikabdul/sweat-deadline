package cloud.cholewa.sweatdeadline.garmin;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Access to Garmin Connect. Secrets ({@code bootstrapTokens}, {@code tokenEncryptionKey}) come from the
 * environment; see docs/deployment/credentials.md.
 *
 * @param apiBaseUrl          base URL of the challenge endpoints
 * @param authBaseUrl         base URL of the token endpoint
 * @param tokenPath           path of the token endpoint (OAuth2 refresh) under {@code authBaseUrl}
 * @param userAgent           {@code User-Agent} sent with every request, the mobile app's one
 * @param bootstrapTokens     the token file of tools/garmin-login, used only while the database has no usable tokens
 * @param tokenEncryptionKey  base64 of 32 random bytes, the AES-GCM key of the stored tokens
 * @param refreshMargin       refresh when the access token expires within this margin
 * @param refreshMaxAge       refresh when the last refresh is older than this, to keep the 30-day chain alive
 * @param timeout             timeout of one HTTP call to Garmin
 * @param completedPageSize   page size of the list of ended challenges
 * @param completedMaxPages   upper bound of pages read from that list in one synchronisation
 */
@ConfigurationProperties("sweat-deadline.garmin")
public record GarminProperties(
    @DefaultValue("https://connectapi.garmin.com") String apiBaseUrl,
    @DefaultValue("https://diauth.garmin.com") String authBaseUrl,
    @DefaultValue("/di-oauth2-service/oauth/token") String tokenPath,
    @DefaultValue("GCM-Android-5.23") String userAgent,
    String bootstrapTokens,
    String tokenEncryptionKey,
    @DefaultValue("15m") Duration refreshMargin,
    @DefaultValue("20h") Duration refreshMaxAge,
    @DefaultValue("30s") Duration timeout,
    @DefaultValue("100") int completedPageSize,
    @DefaultValue("10") int completedMaxPages
) {

    @Override
    public String toString() {
        return "GarminProperties[apiBaseUrl=%s, authBaseUrl=%s, secrets=<redacted>]".formatted(apiBaseUrl, authBaseUrl);
    }
}
