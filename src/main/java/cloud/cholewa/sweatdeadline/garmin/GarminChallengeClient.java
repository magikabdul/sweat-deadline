package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.net.URI;
import java.util.List;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriBuilder;
import reactor.core.publisher.Mono;

/**
 * Reads the owner's joined challenges from the unofficial Garmin Connect endpoints (GET only).
 *
 * <p>A 401 triggers one token refresh and one repeat of the request; a second 401 marks the chain "login
 * required". 403, 429 and every other failure are reported at once, without retries.
 */
@Slf4j
@Component
public class GarminChallengeClient {

    static final String NON_COMPLETED = "/badgechallenge-service/badgeChallenge/non-completed";
    static final String COMPLETED = "/badgechallenge-service/badgeChallenge/completed";
    static final String BADGE_CHALLENGE = "/badgechallenge-service/badgeChallenge/{uuid}";
    static final String VIRTUAL_IN_PROGRESS = "/badgechallenge-service/virtualChallenge/inProgress";
    private static final String START = "start";
    private static final String LIMIT = "limit";
    private static final int JOINED_LIMIT = 100;
    private static final ParameterizedTypeReference<List<GarminChallenge>> LIST = new ParameterizedTypeReference<>() {
    };

    private final WebClient client;
    private final GarminTokenService tokens;
    private final GarminProperties properties;

    public GarminChallengeClient(WebClient.Builder builder, GarminTokenService tokens, GarminProperties properties) {
        this.client = GarminHttp.webClient(builder, properties.apiBaseUrl(), properties);
        this.tokens = tokens;
        this.properties = properties;
    }

    /**
     * Joined badge challenges that have not ended: running and upcoming, earned or not.
     */
    public Mono<List<GarminChallenge>> joinedBadgeChallenges() {
        return getList("Garmin joined badge challenges", uri -> uri.path(NON_COMPLETED)
            .queryParam(START, 1).queryParam(LIMIT, JOINED_LIMIT).build());
    }

    /**
     * Joined virtual (expedition) challenges in progress.
     */
    public Mono<List<GarminChallenge>> joinedVirtualChallenges() {
        return getList("Garmin joined virtual challenges", uri -> uri.path(VIRTUAL_IN_PROGRESS)
            .queryParam(START, 1).queryParam(LIMIT, JOINED_LIMIT).build());
    }

    /**
     * One page of the joined challenges that ended, oldest first. {@code start} is 1-based; whether it counts
     * entries or pages is not verified (docs/garmin/integration.md).
     */
    public Mono<List<GarminChallenge>> completedBadgeChallenges(int start) {
        return getList("Garmin ended badge challenges", uri -> uri.path(COMPLETED)
            .queryParam(START, start).queryParam(LIMIT, properties.completedPageSize()).build());
    }

    /**
     * One badge challenge; fails with {@link GarminFailure#NOT_FOUND} for an unknown id.
     */
    public Mono<GarminChallenge> badgeChallenge(String uuid) {
        return get("Garmin badge challenge", uri -> uri.path(BADGE_CHALLENGE).build(uuid),
            ParameterizedTypeReference.forType(GarminChallenge.class));
    }

    private Mono<List<GarminChallenge>> getList(String call, Function<UriBuilder, URI> uri) {
        // only an explicit [] is an empty list: a missing body must not make every stored challenge look gone
        return get(call, uri, LIST).switchIfEmpty(Mono.error(() -> new GarminException(GarminFailure.BAD_RESPONSE,
            call + " answered without a body")));
    }

    private <T> Mono<T> get(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type) {
        return tokens.accessToken()
            .flatMap(token -> exchange(call, uri, type, token)
                .onErrorResume(Unauthorized.class, first -> {
                    log.info("{} answered 401; refreshing the Garmin tokens once", call);
                    return tokens.refreshAfterUnauthorized(token)
                        .flatMap(fresh -> exchange(call, uri, type, fresh))
                        .onErrorResume(Unauthorized.class, second -> tokens.markLoginRequired("UNAUTHORIZED_AFTER_REFRESH")
                            .then(Mono.error(new GarminException(GarminFailure.LOGIN_REQUIRED,
                                call + " answered 401 after a token refresh"))));
                }));
    }

    private <T> Mono<T> exchange(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type,
                                 String token) {
        return client.get()
            .uri(uri)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .exchangeToMono(response -> {
                if (response.statusCode().is2xxSuccessful()) {
                    return response.bodyToMono(type);
                }
                Throwable failure = response.statusCode().value() == 401
                    ? new Unauthorized()
                    : GarminHttp.failureFor(response.statusCode(), call);
                return response.releaseBody().then(Mono.error(failure));
            })
            .timeout(properties.timeout())
            .onErrorMap(e -> e instanceof Unauthorized ? e : GarminHttp.translate(e, call));
    }

    /**
     * Internal signal of a 401, never leaves this class.
     */
    private static final class Unauthorized extends RuntimeException {

        Unauthorized() {
            super("401", null, false, false);
        }
    }
}
