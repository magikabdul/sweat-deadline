package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.model.GarminAdHocChallenges;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import cloud.cholewa.sweatdeadline.garmin.model.GarminProfile;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientResponse;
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
    static final String ACTIVE_AD_HOC = "/challenge-service/challenge/active";
    static final String PROFILE = "/userprofile-service/socialProfile";
    static final String LAST_USED_DEVICE = "/device-service/deviceservice/mylastused";
    /** Not verified against the real account yet (docs/garmin/integration.md, "Last watch upload"). */
    static final String UPLOAD_TIME = "lastUsedDeviceUploadTime";
    private static final String START = "start";
    private static final String LIMIT = "limit";
    private static final String INCLUDE_EXCLUSIVE = "includeExclusive";
    private static final int JOINED_LIMIT = 100;
    private static final ParameterizedTypeReference<List<GarminChallenge>> LIST = new ParameterizedTypeReference<>() {
    };

    private static final ParameterizedTypeReference<GarminProfile> PROFILE_TYPE =
        ParameterizedTypeReference.forType(GarminProfile.class);
    private static final ParameterizedTypeReference<GarminAdHocChallenges> ACTIVE_TYPE =
        ParameterizedTypeReference.forType(GarminAdHocChallenges.class);

    private static final ParameterizedTypeReference<Map<String, Object>> FIELDS = new ParameterizedTypeReference<>() {
    };

    private final AtomicBoolean fieldsLogged = new AtomicBoolean();
    private final AtomicBoolean playerFieldsLogged = new AtomicBoolean();
    private final WebClient client;
    private final GarminTokenService tokens;
    private final GarminProperties properties;

    public GarminChallengeClient(WebClient.Builder builder, GarminTokenService tokens, GarminProperties properties) {
        this.client = GarminHttp.webClient(builder, properties.apiBaseUrl(), properties);
        this.tokens = tokens;
        this.properties = properties;
    }

    /**
     * Joined badge challenges that have not ended: running and upcoming, earned or not. {@code includeExclusive}
     * adds the exclusive (Garmin Connect+) challenges, which the list leaves out otherwise.
     */
    public Mono<List<GarminChallenge>> joinedBadgeChallenges() {
        return getList("Garmin joined badge challenges", uri -> exclusivePage(uri, NON_COMPLETED, 1, JOINED_LIMIT));
    }

    /**
     * Joined virtual (expedition) challenges in progress.
     */
    public Mono<List<GarminChallenge>> joinedVirtualChallenges() {
        return getList("Garmin joined virtual challenges", uri -> page(uri, VIRTUAL_IN_PROGRESS, 1, JOINED_LIMIT));
    }

    /**
     * The owner's running ad-hoc step challenges (the weekly "40K steps" one), each with the owner's own total.
     * Two requests: the owner's profile id, then {@code challenge-service/challenge/active}.
     */
    public Mono<List<GarminChallenge>> joinedAdHocChallenges() {
        return required(get("Garmin own profile", GarminChallengeClient::profileUri,
            PROFILE_TYPE), "Garmin own profile")
            .flatMap(this::activeAdHoc);
    }

    private Mono<List<GarminChallenge>> activeAdHoc(GarminProfile profile) {
        Long ownerId = profile.ownerId();
        if (ownerId == null) {
            return Mono.error(new GarminException(GarminFailure.BAD_RESPONSE, "Garmin own profile has no profileId"));
        }
        return required(get("Garmin ad-hoc challenges", GarminChallengeClient::activeAdHocUri,
            ACTIVE_TYPE), "Garmin ad-hoc challenges")
            .doOnNext(this::logPlayerFields)
            .map(active -> GarminAdHoc.of(active, ownerId));
    }

    private void logPlayerFields(GarminAdHocChallenges active) {
        String fields = GarminAdHoc.playerFields(active);
        if (!fields.isEmpty() && playerFieldsLogged.compareAndSet(false, true)) {
            log.info("Garmin ad-hoc players answer with the fields {}", fields);
        }
    }

    /**
     * When the owner's device last uploaded to Garmin; empty when Garmin has no such time. The endpoint is not
     * verified, so a refusal never marks the token chain as needing a new login: the challenge reads decide that.
     */
    public Mono<Instant> lastWatchUpload() {
        String call = "Garmin last used device";
        return tokens.accessToken()
            .flatMap(token -> requestLight(call, token))
            .switchIfEmpty(Mono.error(() -> noBody(call)))
            .flatMap(this::uploadTime);
    }

    private Mono<Map<String, Object>> requestLight(String call, String token) {
        return exchange(call, GarminChallengeClient::lastUsedDeviceUri, FIELDS, token)
            .onErrorResume(Unauthorized.class, first -> retryLight(call, token));
    }

    private Mono<Map<String, Object>> retryLight(String call, String rejectedToken) {
        return tokens.refreshAfterUnauthorized(rejectedToken)
            .flatMap(fresh -> exchange(call, GarminChallengeClient::lastUsedDeviceUri, FIELDS, fresh))
            .onErrorMap(Unauthorized.class, second -> new GarminException(GarminFailure.BAD_RESPONSE,
                call + " answered 401 after a token refresh"));
    }

    private static URI lastUsedDeviceUri(UriBuilder uri) {
        return uri.path(LAST_USED_DEVICE).build();
    }

    /** The field names (never the values) are logged once, to verify them against a real answer. */
    private Mono<Instant> uploadTime(Map<String, Object> answer) {
        if (fieldsLogged.compareAndSet(false, true)) {
            log.info("Garmin last used device answers with the fields {}", answer.keySet());
        }
        if (!answer.containsKey(UPLOAD_TIME)) {
            return Mono.error(unreadableUploadTime("is missing among " + answer.keySet()));
        }
        return switch (answer.get(UPLOAD_TIME)) {
            case null -> Mono.empty();
            case Number millis -> Mono.just(Instant.ofEpochMilli(millis.longValue()));
            case Object other -> Mono.error(unreadableUploadTime("is a " + other.getClass().getSimpleName()));
        };
    }

    private static GarminException unreadableUploadTime(String problem) {
        return new GarminException(GarminFailure.BAD_RESPONSE, "Garmin last used device: " + UPLOAD_TIME + " " + problem);
    }

    private static <T> Mono<T> required(Mono<T> call, String name) {
        return call.switchIfEmpty(Mono.error(() -> noBody(name)));
    }

    /**
     * One page of the joined challenges that ended, oldest first. {@code start} is 1-based; whether it counts
     * entries or pages is not verified (docs/garmin/integration.md).
     */
    public Mono<List<GarminChallenge>> completedBadgeChallenges(int start) {
        return getList("Garmin ended badge challenges", uri -> exclusivePage(uri, COMPLETED, start, properties.completedPageSize()));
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
        return get(call, uri, LIST).switchIfEmpty(Mono.error(() -> noBody(call)));
    }

    private static URI page(UriBuilder uri, String path, int start, int limit) {
        return uri.path(path).queryParam(START, start).queryParam(LIMIT, limit).build();
    }

    private static URI profileUri(UriBuilder uri) {
        return uri.path(PROFILE).build();
    }

    private static URI activeAdHocUri(UriBuilder uri) {
        return uri.path(ACTIVE_AD_HOC).build();
    }

    private static URI exclusivePage(UriBuilder uri, String path, int start, int limit) {
        return uri.path(path).queryParam(START, start).queryParam(LIMIT, limit).queryParam(INCLUDE_EXCLUSIVE, true).build();
    }

    private static GarminException noBody(String call) {
        return new GarminException(GarminFailure.BAD_RESPONSE, call + " answered without a body");
    }

    private <T> Mono<T> get(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type) {
        return tokens.accessToken()
            .flatMap(token -> getOnce(call, uri, type, token));
    }

    /** One request; after a 401 the tokens are refreshed and the request repeated once. */
    private <T> Mono<T> getOnce(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type,
                                String token) {
        return exchange(call, uri, type, token)
            .onErrorResume(Unauthorized.class, first -> afterRefresh(call, uri, type, token));
    }

    private <T> Mono<T> afterRefresh(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type,
                                     String rejectedToken) {
        log.info("{} answered 401; refreshing the Garmin tokens once", call);
        return tokens.refreshAfterUnauthorized(rejectedToken)
            .flatMap(fresh -> exchange(call, uri, type, fresh))
            .onErrorResume(Unauthorized.class, second -> loginRequired(call));
    }

    private <T> Mono<T> loginRequired(String call) {
        return tokens.markLoginRequired("UNAUTHORIZED_AFTER_REFRESH")
            .then(Mono.error(new GarminException(GarminFailure.LOGIN_REQUIRED, call + " answered 401 after a token refresh")));
    }

    private <T> Mono<T> exchange(String call, Function<UriBuilder, URI> uri, ParameterizedTypeReference<T> type,
                                 String token) {
        log.info("Request: {}", call);
        return client.get()
            .uri(uri)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .exchangeToMono(response -> body(response, type, call))
            .timeout(properties.timeout())
            .onErrorMap(e -> translate(e, call));
    }

    private static <T> Mono<T> body(ClientResponse response, ParameterizedTypeReference<T> type, String call) {
        if (response.statusCode().is2xxSuccessful()) {
            return response.bodyToMono(type);
        }
        Throwable failure = response.statusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)
            ? new Unauthorized()
            : GarminHttp.failureFor(response.statusCode(), call);
        return response.releaseBody().then(Mono.error(failure));
    }

    private static Throwable translate(Throwable e, String call) {
        if (e instanceof Unauthorized) {
            return e;
        }
        return GarminHttp.translate(e, call);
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
