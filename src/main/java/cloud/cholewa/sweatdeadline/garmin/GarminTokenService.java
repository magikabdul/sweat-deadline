package cloud.cholewa.sweatdeadline.garmin;

import cloud.cholewa.sweatdeadline.garmin.GarminConnection.State;
import cloud.cholewa.sweatdeadline.garmin.GarminTokenStore.Row;
import cloud.cholewa.sweatdeadline.garmin.GarminTokenStore.TokenOrigin;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Owns the Garmin token chain: imports it once from {@code GARMIN_BOOTSTRAP_TOKENS}, keeps it encrypted in the
 * database and refreshes it.
 *
 * <p>Rules (docs/garmin/integration.md): a refresh is due when the access token expires within
 * {@code refresh-margin} or the last refresh is older than {@code refresh-max-age}; one refresh runs at a time; the
 * rotated pair is saved before it is used, and a refresh that started completes even if its caller goes away;
 * Garmin refusing the refresh token marks the chain "login required" and nothing retries it.
 */
@Slf4j
@Service
public class GarminTokenService {

    private static final Duration FALLBACK_ACCESS_LIFETIME = Duration.ofHours(1);
    private static final String UNREADABLE = "TOKENS_UNREADABLE";

    private final GarminTokenStore store;
    private final TokenCipher cipher;
    private final GarminAuthClient authClient;
    private final GarminProperties properties;
    private final JsonMapper mapper;
    private final Clock clock;
    private final Optional<GarminTokens> bootstrap;
    private final AtomicReference<Mono<String>> refreshInFlight = new AtomicReference<>();

    public GarminTokenService(
        GarminTokenStore store,
        TokenCipher cipher,
        GarminAuthClient authClient,
        GarminProperties properties,
        JsonMapper mapper,
        Clock clock
    ) {
        this.store = store;
        this.cipher = cipher;
        this.authClient = authClient;
        this.properties = properties;
        this.mapper = mapper;
        this.clock = clock;
        this.bootstrap = parseBootstrap(properties.bootstrapTokens());
    }

    /**
     * The state of the token chain, without calling Garmin.
     */
    public Mono<GarminConnection> connection() {
        if (!cipher.isConfigured()) {
            return Mono.just(GarminConnection.of(State.NOT_CONFIGURED, cipher.problem()));
        }
        return current()
            .map(this::connection)
            .switchIfEmpty(Mono.fromSupplier(() -> GarminConnection.of(State.NO_TOKENS, noTokensReason())));
    }

    private GarminConnection connection(Row row) {
        String problem = problem(row);
        State state = problem != null ? State.LOGIN_REQUIRED : State.READY;
        return new GarminConnection(state, problem, row.accessExpiresAt(), row.refreshExpiresAt(), row.refreshedAt());
    }

    /**
     * A valid access token, refreshed first when due.
     */
    public Mono<String> accessToken() {
        return usableRow().flatMap(this::accessToken);
    }

    private Mono<String> accessToken(Row row) {
        return decrypt(row).flatMap(tokens -> accessToken(row, tokens));
    }

    private Mono<String> accessToken(Row row, GarminTokens tokens) {
        if (refreshDue(row)) {
            return refresh(tokens.accessToken());
        }
        return Mono.just(tokens.accessToken());
    }

    /**
     * Garmin answered 401 to {@code rejectedAccessToken}: refresh once, unless another caller already did.
     */
    public Mono<String> refreshAfterUnauthorized(String rejectedAccessToken) {
        return usableRow().then(refresh(rejectedAccessToken));
    }

    public Mono<Void> markLoginRequired(String reason) {
        log.warn("Garmin login required: {}", describe(reason));
        return store.markLoginRequired(reason, clock.instant());
    }

    private Mono<Row> usableRow() {
        if (!cipher.isConfigured()) {
            return Mono.error(new GarminException(GarminFailure.NOT_CONFIGURED, cipher.problem()));
        }
        return current()
            .switchIfEmpty(Mono.error(() -> new GarminException(GarminFailure.NO_TOKENS, noTokensReason())))
            .flatMap(GarminTokenService::usable);
    }

    private static Mono<Row> usable(Row row) {
        if (row.loginRequired()) {
            return Mono.error(new GarminException(GarminFailure.LOGIN_REQUIRED, describe(row.loginRequiredReason())));
        }
        return Mono.just(row);
    }

    /**
     * The stored row; the bootstrap file is imported when there is none, or when the stored chain needs a new
     * login and the bootstrap file is a different one (the owner logged in again). Both writes are conditional on
     * the row they were decided on, so a caller that read the table earlier never overwrites a chain that another
     * caller imported or refreshed in the meantime; the row is read again afterwards.
     */
    private Mono<Row> current() {
        return store.find()
            .flatMap(this::orBootstrap)
            .switchIfEmpty(Mono.defer(() -> importBootstrap(null)));
    }

    private Mono<Row> orBootstrap(Row row) {
        if (replacedByBootstrap(row)) {
            return importBootstrap(row);
        }
        return Mono.just(row);
    }

    private boolean replacedByBootstrap(Row row) {
        return (row.loginRequired() || !readable(row))
            && bootstrap.map(GarminTokens::refreshTokenFingerprint)
                .filter(fingerprint -> !fingerprint.equals(row.bootstrapFingerprint()))
                .isPresent();
    }

    private Mono<Row> importBootstrap(Row seen) {
        if (bootstrap.isEmpty()) {
            return Mono.empty();
        }
        GarminTokens tokens = bootstrap.get();
        Instant now = clock.instant();
        Row row = new Row(
            cipher.encrypt(toJson(tokens)),
            tokens.accessTokenExpiry(mapper).orElse(now),
            null,
            null,
            TokenOrigin.BOOTSTRAP,
            tokens.refreshTokenFingerprint(),
            false,
            null,
            now);
        return (seen == null ? store.insertIfAbsent(row) : store.replace(row, seen.payload()))
            .doOnNext(GarminTokenService::logImported)
            .then(store.find());
    }

    private static void logImported(boolean imported) {
        if (imported) {
            log.info("Garmin tokens imported from GARMIN_BOOTSTRAP_TOKENS; the application owns the token chain from now on");
        }
    }

    /**
     * Joins the refresh in flight or starts one; registered only on subscription, so it can never stay stuck.
     */
    private Mono<String> refresh(String staleAccessToken) {
        return Mono.defer(() -> joinOrStartRefresh(staleAccessToken));
    }

    private Mono<String> joinOrStartRefresh(String staleAccessToken) {
        while (true) {
            Mono<String> running = refreshInFlight.get();
            if (running != null) {
                return running;
            }
            AtomicReference<Mono<String>> self = new AtomicReference<>();
            // toFuture() subscribes once and is not cancelled with the caller: a rotated pair is always saved
            Mono<String> created = Mono.defer(() -> detachedRefresh(staleAccessToken))
                .doFinally(signal -> refreshInFlight.compareAndSet(self.get(), null))
                .cache();
            self.set(created);
            if (refreshInFlight.compareAndSet(null, created)) {
                return created;
            }
        }
    }

    private Mono<String> detachedRefresh(String staleAccessToken) {
        return Mono.fromFuture(doRefresh(staleAccessToken).toFuture(), true);
    }

    private Mono<String> doRefresh(String staleAccessToken) {
        return store.find()
            .switchIfEmpty(Mono.error(() -> new GarminException(GarminFailure.NO_TOKENS, noTokensReason())))
            .flatMap(row -> refreshRow(row, staleAccessToken));
    }

    private Mono<String> refreshRow(Row row, String staleAccessToken) {
        return decrypt(row).flatMap(tokens -> refreshTokens(row, tokens, staleAccessToken));
    }

    /** Refreshes {@code tokens}, unless another caller already replaced the stale access token. */
    private Mono<String> refreshTokens(Row row, GarminTokens tokens, String staleAccessToken) {
        if (!tokens.accessToken().equals(staleAccessToken) && !refreshDue(row)) {
            return Mono.just(tokens.accessToken());
        }
        return authClient.refresh(tokens.clientId(), tokens.refreshToken())
            .onErrorResume(GarminException.class, this::markRejected)
            .flatMap(response -> saveRotated(row, tokens, response));
    }

    private <T> Mono<T> markRejected(GarminException e) {
        if (e.getFailure() == GarminFailure.LOGIN_REQUIRED) {
            return markLoginRequired("REFRESH_REJECTED").then(Mono.error(e));
        }
        return Mono.error(e);
    }

    private Mono<String> saveRotated(Row previous, GarminTokens tokens, GarminAuthClient.TokenResponse response) {
        GarminTokens rotated = tokens.withRotated(response.accessToken(), response.refreshToken());
        Instant now = clock.instant();
        Instant accessExpiresAt = rotated.accessTokenExpiry(mapper).orElseGet(() -> now.plus(accessLifetime(response)));
        Instant refreshExpiresAt = response.refreshTokenExpiresIn() != null
            ? now.plusSeconds(response.refreshTokenExpiresIn())
            : previous.refreshExpiresAt();
        Row row = new Row(cipher.encrypt(toJson(rotated)), accessExpiresAt, refreshExpiresAt, now, TokenOrigin.REFRESH,
            previous.bootstrapFingerprint(), false, null, now);
        return store.save(row)
            .retryWhen(Retry.backoff(3, Duration.ofMillis(500)))
            .doOnError(e -> log.error("Garmin rotated the tokens but saving them failed; "
                + "a new login with tools/garmin-login may be needed", e))
            .doOnSuccess(ignored -> log.info("Garmin tokens refreshed; access token valid until {}, refresh token until {}",
                accessExpiresAt, refreshExpiresAt))
            .thenReturn(rotated.accessToken());
    }

    private static Duration accessLifetime(GarminAuthClient.TokenResponse response) {
        if (response.expiresIn() == null) {
            return FALLBACK_ACCESS_LIFETIME;
        }
        return Duration.ofSeconds(response.expiresIn());
    }

    private boolean refreshDue(Row row) {
        Instant now = clock.instant();
        return !now.isBefore(row.accessExpiresAt().minus(properties.refreshMargin()))
            || row.refreshedAt() == null
            || !now.isBefore(row.refreshedAt().plus(properties.refreshMaxAge()));
    }

    /**
     * Tokens that do not decrypt are reported, never marked in the database: with a wrong
     * {@code GARMIN_TOKEN_ENCRYPTION_KEY}, restoring the right key recovers the chain.
     */
    private Mono<GarminTokens> decrypt(Row row) {
        GarminTokens tokens = read(row);
        return tokens != null
            ? Mono.just(tokens)
            : Mono.error(new GarminException(GarminFailure.LOGIN_REQUIRED, describe(UNREADABLE)));
    }

    private String problem(Row row) {
        if (row.loginRequired()) {
            return describe(row.loginRequiredReason());
        }
        return readable(row) ? null : describe(UNREADABLE);
    }

    private boolean readable(Row row) {
        return read(row) != null;
    }

    private GarminTokens read(Row row) {
        try {
            GarminTokens tokens = mapper.readValue(cipher.decrypt(row.payload()), GarminTokens.class);
            return tokens.isComplete() ? tokens : null;
        } catch (GarminException | JacksonException e) {
            return null;
        }
    }

    private String toJson(GarminTokens tokens) {
        return mapper.writeValueAsString(tokens);
    }

    private String noTokensReason() {
        return properties.bootstrapTokens() == null || properties.bootstrapTokens().isBlank()
            ? "No Garmin tokens: run tools/garmin-login and pass the file in GARMIN_BOOTSTRAP_TOKENS"
            : "GARMIN_BOOTSTRAP_TOKENS is not a valid token file of tools/garmin-login";
    }

    private Optional<GarminTokens> parseBootstrap(String json) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            GarminTokens tokens = mapper.readValue(json, GarminTokens.class);
            if (tokens.isComplete()) {
                return Optional.of(tokens);
            }
        } catch (JacksonException e) {
            // reported below without the content
        }
        log.warn("GARMIN_BOOTSTRAP_TOKENS is set but is not a valid token file of tools/garmin-login; it is ignored");
        return Optional.empty();
    }

    static String describe(String reason) {
        if (reason == null) {
            return "Garmin refused the tokens: run tools/garmin-login again";
        }
        return switch (reason) {
            case "REFRESH_REJECTED" -> "Garmin refused the refresh token: run tools/garmin-login again";
            case "UNAUTHORIZED_AFTER_REFRESH" -> "Garmin refused a freshly refreshed token: run tools/garmin-login again";
            case UNREADABLE -> "Stored Garmin tokens cannot be decrypted: restore the previous "
                + "GARMIN_TOKEN_ENCRYPTION_KEY, or run tools/garmin-login again";
            default -> "Garmin refused the tokens (" + reason + "): run tools/garmin-login again";
        };
    }
}
