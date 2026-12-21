package cloud.cholewa.sweatdeadline.challenge.api;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.oneTime;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.run;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.virtual;
import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.challenge.ChallengeRepository;
import cloud.cholewa.sweatdeadline.challenge.ChallengeSource;
import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.reactive.server.WebTestClient;

class ChallengeApiIT extends IntegrationTest {

    @Autowired
    private WebTestClient client;
    @Autowired
    private SyncService sync;
    @Autowired
    private ChallengeRepository challenges;

    @BeforeEach
    void twoDaysOfData() {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(
            GarminSamples.jwt(Instant.parse("2026-12-12T05:00:00Z"), "access"), "cmVmcmVzaA=="));
        GARMIN.respond(VIRTUAL, 200, list(virtual("1000.0", null)));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), run("40000.0", null), oneTime(null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 10, 23, 45));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("90000.0", null), run("42000.0", null), oneTime(null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 45));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("100000.0", null), run("42000.0", null), oneTime(null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    @Test
    void currentChallengesComeMostAtRiskFirstWithTheirPace() {
        client.get().uri("/api/challenges").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.length()").isEqualTo(4)
            // running ones first, the one needing the most per day relative to its plan first
            .jsonPath("$[0].name").isEqualTo("December Step Month")
            .jsonPath("$[0].phase").isEqualTo("RUNNING")
            .jsonPath("$[0].unit").isEqualTo("STEPS")
            .jsonPath("$[0].progress").isEqualTo(100000.0)
            .jsonPath("$[0].percent").isEqualTo(33.3)
            .jsonPath("$[0].pace.daysLeft").isEqualTo(21)
            .jsonPath("$[0].pace.requiredPerDay").isEqualTo(9523.81)
            .jsonPath("$[0].pace.paceRatio").isEqualTo(0.984)
            .jsonPath("$[0].pace.status").isEqualTo("ON_TRACK")
            .jsonPath("$[1].name").isEqualTo("Run 50 Miles in December")
            .jsonPath("$[1].unit").isEqualTo("DISTANCE_M")
            .jsonPath("$[1].pace.paceRatio").isEqualTo(0.706)
            .jsonPath("$[2].name").isEqualTo("Virtual Climb")
            .jsonPath("$[2].pace.status").isEqualTo("NOT_APPLICABLE")
            .jsonPath("$[3].name").isEqualTo("Weekend 15K")
            .jsonPath("$[3].phase").isEqualTo("UPCOMING")
            .jsonPath("$[3].progress").doesNotExist();
    }

    @Test
    void theMonthListsEveryChallengeOverlappingIt() {
        client.get().uri("/api/challenges?month=2026-12").exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.length()").isEqualTo(4);
        client.get().uri("/api/challenges?month=2026-11").exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.length()").isEqualTo(0);
        client.get().uri("/api/challenges?month=december").exchange()
            .expectStatus().isBadRequest();
    }

    @Test
    void oneChallengeAndItsHistory() {
        long id = challenges.findBySourceAndGarminUuid(ChallengeSource.BADGE, GarminSamples.STEPS_UUID).block().getId();

        client.get().uri("/api/challenges/{id}", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.name").isEqualTo("December Step Month");
        client.get().uri("/api/challenges/{id}/history", id).exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.challenge.id").isEqualTo(id)
            .jsonPath("$.days.length()").isEqualTo(2)
            .jsonPath("$.days[0].date").isEqualTo("2026-12-10")
            .jsonPath("$.days[0].quality").isEqualTo("PARTIAL")
            .jsonPath("$.days[0].delta").isEqualTo(15000.0)
            .jsonPath("$.days[1].quality").isEqualTo("COMPLETE")
            .jsonPath("$.days[1].delta").isEqualTo(10000.0);
        client.get().uri("/api/challenges/999999").exchange().expectStatus().isNotFound();
        client.get().uri("/api/challenges/999999/history").exchange().expectStatus().isNotFound();
    }

    @Test
    void whatChangedOnADay() {
        client.get().uri("/api/days/2026-12-11").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.date").isEqualTo("2026-12-11")
            .jsonPath("$.challenges.length()").isEqualTo(3)
            .jsonPath("$.challenges[?(@.challenge.name == 'December Step Month')].progress.delta").isEqualTo(10000.0)
            .jsonPath("$.challenges[?(@.challenge.name == 'Run 50 Miles in December')].progress.delta").isEqualTo(0.0)
            .jsonPath("$.syncRuns.length()").isEqualTo(1)
            .jsonPath("$.joined.length()").isEqualTo(0);
        client.get().uri("/api/days/yesterday").exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.date").isEqualTo("2026-12-10");
        client.get().uri("/api/days/today").exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.date").isEqualTo("2026-12-11");
        client.get().uri("/api/days/11-12-2026").exchange().expectStatus().isBadRequest();
    }

    @Test
    void synchronisationStateAndOnDemandRuns() {
        client.get().uri("/api/sync").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.garmin.state").isEqualTo("READY")
            .jsonPath("$.loginNeeded").isEqualTo(false)
            .jsonPath("$.problems.length()").isEqualTo(0)
            .jsonPath("$.running").isEqualTo(false)
            .jsonPath("$.stale").isEqualTo(false)
            .jsonPath("$.lastRun.status").isEqualTo("OK")
            .jsonPath("$.lastSuccessfulRun.challenges").isEqualTo(4);

        client.post().uri("/api/sync").exchange()
            .expectStatus().isEqualTo(429);
        CLOCK.set(LocalDateTime.of(2026, 12, 12, 0, 10));
        client.post().uri("/api/sync").exchange()
            .expectStatus().isAccepted()
            .expectBody().jsonPath("$.trigger").isEqualTo("MANUAL");
        client.post().uri("/api/sync").exchange()
            .expectStatus().isEqualTo(429)
            .expectHeader().exists("Retry-After");

        awaitIdle();
        CLOCK.set(LocalDateTime.of(2026, 12, 13, 12, 0));
        client.get().uri("/api/sync").exchange()
            .expectBody().jsonPath("$.stale").isEqualTo(true);
    }

    private void awaitIdle() {
        long deadline = System.currentTimeMillis() + 5000;
        while (sync.isRunning()) {
            assertThat(System.currentTimeMillis()).isLessThan(deadline);
            Thread.onSpinWait();
        }
    }
}
