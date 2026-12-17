package cloud.cholewa.sweatdeadline;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.challenge.SyncRun;
import cloud.cholewa.sweatdeadline.challenge.SyncRunRepository;
import cloud.cholewa.sweatdeadline.challenge.SyncScheduler;
import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * A first deployment: database ready, no Garmin tokens handed over yet, scheduling on. The application starts,
 * serves the API and says clearly that a Garmin login is needed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class NoGarminTokensIT {

    private static final String DATABASE = "no_tokens";

    @Autowired
    private WebTestClient client;
    @Autowired
    private SyncScheduler scheduler;
    @Autowired
    private SyncService sync;
    @Autowired
    private SyncRunRepository runs;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationTest.createDatabase(DATABASE);
        IntegrationTest.database(registry, DATABASE);
        IntegrationTest.garmin(registry);
        registry.add("sweat-deadline.garmin.bootstrap-tokens", () -> "");
        registry.add("sweat-deadline.sync.scheduling-enabled", () -> "true");
    }

    @Test
    void startsAndReportsThatAGarminLoginIsNeeded() {
        SyncRun startup = awaitFinishedRun();
        assertThat(startup.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(startup.getErrorCode()).isEqualTo("NO_TOKENS");

        client.get().uri("/api/sync").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.garmin.state").isEqualTo("NO_TOKENS")
            .jsonPath("$.garmin.reason").value(reason -> assertThat(reason.toString()).contains("tools/garmin-login"))
            .jsonPath("$.loginNeeded").isEqualTo(true)
            .jsonPath("$.stale").isEqualTo(true)
            .jsonPath("$.lastRun.errorCode").isEqualTo("NO_TOKENS")
            .jsonPath("$.lastSuccessfulRun").doesNotExist();
        client.get().uri("/api/challenges").exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.length()").isEqualTo(0);
        client.get().uri("/api/status").exchange().expectStatus().isOk();

        scheduler.keepTokensAlive();
        scheduler.morning();
        scheduler.evening();
        awaitIdle();
        assertThat(runs.count().block()).isBetween(2L, 3L);
    }

    private SyncRun awaitFinishedRun() {
        long deadline = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < deadline) {
            SyncRun last = runs.findFirstByOrderByStartedAtDesc().block();
            if (last != null && last.getStatus() != SyncStatus.RUNNING) {
                return last;
            }
            Thread.onSpinWait();
        }
        throw new AssertionError("The start-up synchronisation did not finish");
    }

    private void awaitIdle() {
        long deadline = System.currentTimeMillis() + 10_000;
        while (sync.isRunning() && System.currentTimeMillis() < deadline) {
            Thread.onSpinWait();
        }
    }
}
