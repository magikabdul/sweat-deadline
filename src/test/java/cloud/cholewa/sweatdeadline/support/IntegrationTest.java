package cloud.cholewa.sweatdeadline.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import cloud.cholewa.sweatdeadline.challenge.GarminBackoff;
import cloud.cholewa.sweatdeadline.challenge.WatchCheckHealth;
import cloud.cholewa.sweatdeadline.challenge.SourceStatus;
import cloud.cholewa.sweatdeadline.challenge.SyncRun;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base of the integration tests: the whole application against PostgreSQL 17 in Docker (Testcontainers, migrated
 * by Flyway) and a stubbed Garmin. One container and one stub serve every test class; each test starts with
 * empty tables, a reset stub and the clock at 2026-12-10 06:40 in Warsaw.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
@Import(IntegrationTest.ClockConfig.class)
public abstract class IntegrationTest {

    public static final String ENCRYPTION_KEY = TestKeys.ENCRYPTION_KEY;
    public static final LocalDateTime START = LocalDateTime.of(2026, 12, 10, 6, 40);
    public static final String BOOTSTRAP_ACCESS = GarminSamples.jwt(Instant.parse("2026-12-10T20:00:00Z"), "bootstrap");
    public static final String BOOTSTRAP_REFRESH = "Ym9vdHN0cmFwLXJlZnJlc2g=";

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    protected static final GarminStub GARMIN = GarminStub.start();
    protected static final MutableClock CLOCK = new MutableClock(START);

    static {
        POSTGRES.start();
    }

    @Autowired
    protected DatabaseClient db;
    @Autowired
    private GarminBackoff backoff;
    @Autowired
    private WatchCheckHealth watchHealth;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        database(registry, POSTGRES.getDatabaseName());
        garmin(registry);
        registry.add("sweat-deadline.garmin.bootstrap-tokens", () -> GarminSamples.tokenFile(BOOTSTRAP_ACCESS, BOOTSTRAP_REFRESH));
    }

    /**
     * Points R2DBC and Flyway at {@code database} in the shared container.
     */
    public static void database(DynamicPropertyRegistry registry, String database) {
        String hostPort = POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT);
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://" + hostPort + "/" + database);
        registry.add("spring.r2dbc.username", POSTGRES::getUsername);
        registry.add("spring.r2dbc.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> "jdbc:postgresql://" + hostPort + "/" + database);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
    }

    /**
     * Points both Garmin clients at the stub; without this a test could reach the real Garmin.
     */
    public static void garmin(DynamicPropertyRegistry registry) {
        registry.add("sweat-deadline.garmin.api-base-url", GARMIN::baseUrl);
        registry.add("sweat-deadline.garmin.auth-base-url", GARMIN::baseUrl);
        registry.add("sweat-deadline.garmin.token-encryption-key", () -> ENCRYPTION_KEY);
        registry.add("sweat-deadline.garmin.completed-page-size", () -> "2");
        registry.add("sweat-deadline.garmin.timeout", () -> "5s");
    }

    /**
     * Creates an empty database in the shared container, for a test that needs its own application context.
     */
    public static void createDatabase(String database) {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
            POSTGRES.getPassword()); Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + database);
            statement.execute("CREATE DATABASE " + database);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void resetState() {
        db.sql("TRUNCATE challenge_snapshot, challenge, available_challenge, badge, sync_run, garmin_token, report_dispatch RESTART IDENTITY CASCADE").then().block();
        GARMIN.reset();
        // the pauses of the refresh are held in memory, shared by the tests of one application context
        backoff.checkSucceeded();
        watchHealth.succeeded();
        backoff.recordOutcome(SyncRun.builder().badgeStatus(SourceStatus.OK).build());
        // no upload of the watch unless a test brings one
        GARMIN.respond(GarminSamples.LAST_USED, 200, GarminSamples.lastUsed(null));
        // no weekly step challenge unless a test brings one
        GARMIN.respond(GarminSamples.PROFILE, 200, GarminSamples.profile());
        GARMIN.respond(GarminSamples.ACTIVE_AD_HOC, 200, "{\"challengeDTOs\": []}");
        // no challenge to join unless a test brings one
        GARMIN.respond(GarminSamples.AVAILABLE, 200, GarminSamples.list());
        // no streaks and badges unless a test brings some
        GARMIN.respond(GarminSamples.BADGES_AVAILABLE, 200, GarminSamples.list());
        GARMIN.respond(GarminSamples.BADGES_EARNED, 200, GarminSamples.list());
        CLOCK.set(START);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfig {

        @Bean
        @Primary
        MutableClock testClock() {
            return CLOCK;
        }
    }
}
