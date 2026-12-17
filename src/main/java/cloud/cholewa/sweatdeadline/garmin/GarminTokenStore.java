package cloud.cholewa.sweatdeadline.garmin;

import java.time.Instant;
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
            .map((r, m) -> new Row(
                r.get("payload", byte[].class),
                r.get("access_expires_at", Instant.class),
                r.get("refresh_expires_at", Instant.class),
                r.get("refreshed_at", Instant.class),
                TokenOrigin.valueOf(r.get("origin", String.class)),
                r.get("bootstrap_fingerprint", String.class),
                Boolean.TRUE.equals(r.get("login_required", Boolean.class)),
                r.get("login_required_reason", String.class),
                r.get("updated_at", Instant.class)))
            .one();
    }

    public Mono<Void> save(Row row) {
        DatabaseClient.GenericExecuteSpec spec = db.sql("""
                INSERT INTO garmin_token (id, payload, access_expires_at, refresh_expires_at, refreshed_at, origin,
                                          bootstrap_fingerprint, login_required, login_required_reason, updated_at)
                VALUES (1, :payload, :accessExpiresAt, :refreshExpiresAt, :refreshedAt, :origin,
                        :fingerprint, :loginRequired, :reason, :updatedAt)
                ON CONFLICT (id) DO UPDATE SET
                    payload = EXCLUDED.payload,
                    access_expires_at = EXCLUDED.access_expires_at,
                    refresh_expires_at = EXCLUDED.refresh_expires_at,
                    refreshed_at = EXCLUDED.refreshed_at,
                    origin = EXCLUDED.origin,
                    bootstrap_fingerprint = EXCLUDED.bootstrap_fingerprint,
                    login_required = EXCLUDED.login_required,
                    login_required_reason = EXCLUDED.login_required_reason,
                    updated_at = EXCLUDED.updated_at""")
            .bind("payload", row.payload())
            .bind("accessExpiresAt", row.accessExpiresAt())
            .bind("origin", row.origin().name())
            .bind("fingerprint", row.bootstrapFingerprint())
            .bind("loginRequired", row.loginRequired())
            .bind("updatedAt", row.updatedAt());
        spec = bindNullable(spec, "refreshExpiresAt", row.refreshExpiresAt(), Instant.class);
        spec = bindNullable(spec, "refreshedAt", row.refreshedAt(), Instant.class);
        spec = bindNullable(spec, "reason", row.loginRequiredReason(), String.class);
        return spec.then();
    }

    public Mono<Void> markLoginRequired(String reason, Instant now) {
        return db.sql("UPDATE garmin_token SET login_required = TRUE, login_required_reason = :reason, updated_at = :now WHERE id = 1")
            .bind("reason", reason)
            .bind("now", now)
            .then();
    }

    private static <T> DatabaseClient.GenericExecuteSpec bindNullable(
        DatabaseClient.GenericExecuteSpec spec, String name, T value, Class<T> type) {
        return value == null ? spec.bindNull(name, type) : spec.bind(name, value);
    }
}
