package cloud.cholewa.sweatdeadline.garmin;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * The DI OAuth2 token endpoint: exchanges a refresh token for a new pair. One call, no retries.
 */
@Component
public class GarminAuthClient {

    static final String TOKEN_PATH = "/di-oauth2-service/oauth/token";
    private static final String CALL = "Garmin token refresh";

    private final WebClient client;
    private final GarminProperties properties;

    public GarminAuthClient(WebClient.Builder builder, GarminProperties properties) {
        this.client = GarminHttp.webClient(builder, properties.authBaseUrl(), properties);
        this.properties = properties;
    }

    /**
     * The token endpoint's answer. {@link #toString()} never shows the tokens.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TokenResponse(
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") Long expiresIn,
        @JsonProperty("refresh_token_expires_in") Long refreshTokenExpiresIn
    ) {

        @Override
        public String toString() {
            return "TokenResponse[expiresIn=%s, refreshTokenExpiresIn=%s]".formatted(expiresIn, refreshTokenExpiresIn);
        }
    }

    /**
     * @return the new pair; fails with {@link GarminFailure#LOGIN_REQUIRED} when Garmin refuses the refresh token
     */
    public Mono<TokenResponse> refresh(String clientId, String refreshToken) {
        String basic = Base64.getEncoder().encodeToString((clientId + ":").getBytes(StandardCharsets.UTF_8));
        return client.post()
            .uri(TOKEN_PATH)
            .header(HttpHeaders.AUTHORIZATION, "Basic " + basic)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(BodyInserters.fromFormData("grant_type", "refresh_token")
                .with("client_id", clientId)
                .with("refresh_token", refreshToken))
            .exchangeToMono(GarminAuthClient::body)
            .timeout(properties.timeout())
            .onErrorMap(e -> GarminHttp.translate(e, CALL))
            .filter(GarminAuthClient::hasAccessToken)
            .switchIfEmpty(Mono.error(() -> new GarminException(GarminFailure.BAD_RESPONSE, CALL + " returned no access token")));
    }

    private static Mono<TokenResponse> body(ClientResponse response) {
        if (response.statusCode().is2xxSuccessful()) {
            return response.bodyToMono(TokenResponse.class);
        }
        return response.releaseBody().then(Mono.error(failure(response)));
    }

    private static GarminException failure(ClientResponse response) {
        return switch (HttpStatus.resolve(response.statusCode().value())) {
            case BAD_REQUEST, UNAUTHORIZED -> new GarminException(GarminFailure.LOGIN_REQUIRED,
                CALL + " was refused with HTTP " + response.statusCode().value());
            case null, default -> GarminHttp.failureFor(response.statusCode(), CALL);
        };
    }

    private static boolean hasAccessToken(TokenResponse token) {
        return token.accessToken() != null && !token.accessToken().isBlank();
    }
}
