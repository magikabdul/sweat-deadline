package cloud.cholewa.sweatdeadline.garmin;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The DI OAuth2 token pair, in the format of the file written by tools/garmin-login (which is also the stored,
 * encrypted format). {@link #toString()} never shows the tokens.
 */
public record GarminTokens(
    @JsonProperty("di_token") String accessToken,
    @JsonProperty("di_refresh_token") String refreshToken,
    @JsonProperty("di_client_id") String clientId
) {

    public boolean isComplete() {
        return notBlank(accessToken) && notBlank(refreshToken) && notBlank(clientId);
    }

    /**
     * The {@code exp} claim of the access token (a JWT); the signature is not checked, the value only schedules
     * the refresh.
     */
    public Optional<Instant> accessTokenExpiry(JsonMapper mapper) {
        try {
            String[] parts = accessToken.split("\\.");
            if (parts.length < 2) {
                return Optional.empty();
            }
            JsonNode claims = mapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
            JsonNode exp = claims.get("exp");
            return exp != null && exp.isNumber() ? Optional.of(Instant.ofEpochSecond(exp.asLong())) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * SHA-256 of the refresh token: recognises a bootstrap file that was already imported without storing the
     * token in clear.
     */
    public String refreshTokenFingerprint() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(refreshToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    public GarminTokens withRotated(String newAccessToken, String newRefreshToken) {
        return new GarminTokens(newAccessToken, notBlank(newRefreshToken) ? newRefreshToken : refreshToken, clientId);
    }

    @Override
    public String toString() {
        return "GarminTokens[<redacted>]";
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
