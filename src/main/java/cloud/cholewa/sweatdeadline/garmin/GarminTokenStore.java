package cloud.cholewa.sweatdeadline.garmin;

import io.r2dbc.spi.Readable;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

/**
 * The single {@code garmin_token} row. Payloads are already encrypted here.
 */
@Repository
@RequiredArgsConstructor
public class GarminTokenStore {

    private static final String INSERT = """
        INSERT INTO garmin_token (id, payload, access_expires_at, refresh_expires_at, refreshed_at, origin,
                                  bootstrap_fingerprint, login_required, login_required_reason, updated_at)
        VALUES (1, :payload, :accessExpiresAt, :refreshExpiresAt, :refreshedAt, :origin,
                :fingerprint, :loginRequired, :reason, :updatedAt)""";

    private final DatabaseClient db;

    /**
     * One stored token chain.
     *
     * @param payload             nonce and AES-GCM ciphertext of {@link GarminTokens} as JSON
     * @param bootstrapFingerprint fingerprint of the refresh token of the bootstrap file it came from
     */
    public record Row(
        byte[] payload,
        Instant accessExpiresAt,
        Instant refreshExpiresAt,
        Instant refreshedAt,
        TokenOrigin origin,
        String bootstrapFingerprint,
        boolean loginRequired,
        String loginRequiredReason,
        Instant updatedAt
    ) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Row(var otherPayload, var otherAccessExpiresAt, var otherRefreshExpiresAt,
                                        var otherRefreshedAt, var otherOrigin, var otherFingerprint,
                                        var otherLoginRequired, var otherReason, var otherUpdatedAt)
                && Arrays.equals(payload, otherPayload)
                && Objects.equals(accessExpiresAt, otherAccessExpiresAt)
                && Objects.equals(refreshExpiresAt, otherRefreshExpiresAt)
                && Objects.equals(refreshedAt, otherRefreshedAt)
                && origin == otherOrigin
                && Objects.equals(bootstrapFingerprint, otherFingerprint)
                && loginRequired == otherLoginRequired
                && Objects.equals(loginRequiredReason, otherReason)
                && Objects.equals(updatedAt, otherUpdatedAt);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(payload) + Objects.hash(accessExpiresAt, refreshExpiresAt, refreshedAt, origin,
                bootstrapFingerprint, loginRequired, loginRequiredReason, updatedAt);
        }

        @Override
        public String toString() {
            return "Row[origin=%s, accessExpiresAt=%s, loginRequired=%s]".formatted(origin, accessExpiresAt, loginRequired);
        }
    }

    public enum TokenOrigin { BOOTSTRAP, REFRESH }

    public Mono<Row> find() {
        return db.sql("""
                SELECT payload, access_expires_at, refresh_expires_at, refreshed_at, origin, bootstrap_fingerprint,
                       login_required, login_required_reason, updated_at
                FROM garmin_token WHERE id = 1""")
            .map(GarminTokenStore::row)
            .one();
    }

    private static Row row(Readable r) {
        return new Row(
            r.get("payload", byte[].class),
            r.get("access_expires_at", Instant.class),
            r.get("refresh_expires_at", Instant.class),
            r.get("refreshed_at", Instant.class),
            TokenOrigin.valueOf(r.get("origin", String.class)),
            r.get("bootstrap_fingerprint", String.class),
            Boolean.TRUE.equals(r.get("login_required", Boolean.class)),
            r.get("login_required_reason", String.class),
            r.get("updated_at", Instant.class));
    }

    /**
     * Stores {@code row}, replacing whatever is there: used for a rotated pair, which Garmin has already issued.
     */
    public Mono<Void> save(Row row) {
        return bindRow(db.sql(INSERT + """
                ON CONFLICT (id) DO UPDATE SET
                    payload = EXCLUDED.payload,
                    access_expires_at = EXCLUDED.access_expires_at,
                    refresh_expires_at = EXCLUDED.refresh_expires_at,
                    refreshed_at = EXCLUDED.refreshed_at,
                    origin = EXCLUDED.origin,
                    bootstrap_fingerprint = EXCLUDED.bootstrap_fingerprint,
                    login_required = EXCLUDED.login_required,
                    login_required_reason = EXCLUDED.login_required_reason,
                    updated_at = EXCLUDED.updated_at"""), row)
            .then();
    }

    /**
     * Stores {@code row} only when there is no row yet; {@code false} when another caller stored one first.
     */
    public Mono<Boolean> insertIfAbsent(Row row) {
        return bindRow(db.sql(INSERT + " ON CONFLICT (id) DO NOTHING"), row)
            .fetch().rowsUpdated()
            .map(GarminTokenStore::changed);
    }

    /**
     * Replaces the stored row only while its payload is still {@code expectedPayload}; {@code false} when another
     * caller changed it in the meantime.
     */
    public Mono<Boolean> replace(Row row, byte[] expectedPayload) {
        return bindRow(db.sql("""
                UPDATE garmin_token SET
                    payload = :payload,
                    access_expires_at = :accessExpiresAt,
                    refresh_expires_at = :refreshExpiresAt,
                    refreshed_at = :refreshedAt,
                    origin = :origin,
                    bootstrap_fingerprint = :fingerprint,
                    login_required = :loginRequired,
                    login_required_reason = :reason,
                    updated_at = :updatedAt
                WHERE id = 1 AND payload = :expectedPayload"""), row)
            .bind("expectedPayload", expectedPayload)
            .fetch().rowsUpdated()
            .map(GarminTokenStore::changed);
    }

    private static DatabaseClient.GenericExecuteSpec bindRow(DatabaseClient.GenericExecuteSpec spec, Row row) {
        spec = spec
            .bind("payload", row.payload())
            .bind("accessExpiresAt", row.accessExpiresAt())
            .bind("origin", row.origin().name())
            .bind("fingerprint", row.bootstrapFingerprint())
            .bind("loginRequired", row.loginRequired())
            .bind("updatedAt", row.updatedAt());
        spec = bindNullable(spec, "refreshExpiresAt", row.refreshExpiresAt(), Instant.class);
        spec = bindNullable(spec, "refreshedAt", row.refreshedAt(), Instant.class);
        return bindNullable(spec, "reason", row.loginRequiredReason(), String.class);
    }

    public Mono<Void> markLoginRequired(String reason, Instant now) {
        return db.sql("UPDATE garmin_token SET login_required = TRUE, login_required_reason = :reason, updated_at = :now WHERE id = 1")
            .bind("reason", reason)
            .bind("now", now)
            .then();
    }

    private static boolean changed(Long count) {
        return count > 0;
    }

    private static <T> DatabaseClient.GenericExecuteSpec bindNullable(
        DatabaseClient.GenericExecuteSpec spec, String name, T value, Class<T> type) {
        return value == null ? spec.bindNull(name, type) : spec.bind(name, value);
    }
}
