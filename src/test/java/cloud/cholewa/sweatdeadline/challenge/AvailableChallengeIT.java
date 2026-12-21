package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.AVAILABLE;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.available;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * The reminder about challenges the owner has not joined (docs/domain/challenges.md, "Available challenges"): what is
 * listed, what joining does, that hiding is for good, and that a failing read never touches the joined challenges.
 */
class AvailableChallengeIT extends IntegrationTest {

    private static final String RUNNING = "00000000000000000000000000000021";
    private static final String UPCOMING = "00000000000000000000000000000022";
    private static final long SIX_HOURS_AND_A_BIT = 7;

    @Autowired
    private SyncService sync;
    @Autowired
    private AvailableChallengeService service;
    @Autowired
    private AvailableChallengeRepository rows;
    @Autowired
    private ChallengeRepository challenges;
    @Autowired
    private SyncRunRepository runs;
    @Autowired
    private ChallengeQueryService queries;
    @Autowired
    private WebTestClient client;

    private int runCount;

    @BeforeEach
    void garminAnswers() {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(
            GarminSamples.jwt(Instant.parse("2026-12-30T05:00:00Z"), "access"), "cmVmcmVzaA=="));
        GARMIN.respond(VIRTUAL, 200, list());
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(AVAILABLE, 200, list(running(), upcoming()));
    }

    @Test
    void listsWhatGarminOffersRunningFirstAndAsksForTheExclusiveOnes() {
        synchronise();

        AvailableChallenges listed = service.list().block();
        assertThat(listed.hidden()).isEmpty();
        assertThat(listed.available()).extracting(AvailableView::name).containsExactly("December Walk", "January Climb");
        AvailableView walk = listed.available().getFirst();
        assertThat(walk.phase()).isEqualTo(ChallengePhase.RUNNING);
        assertThat(walk.daysRunning()).isEqualTo(9);
        assertThat(walk.daysLeft()).isEqualTo(22);
        assertThat(walk.requiredPerDay()).isEqualByComparingTo("13636.364");
        assertThat(walk.plannedPerDay()).isEqualByComparingTo("9677.419");
        AvailableView climb = listed.available().getLast();
        assertThat(climb.phase()).isEqualTo(ChallengePhase.UPCOMING);
        assertThat(climb.daysToStart()).isEqualTo(22);
        assertThat(GARMIN.requests(AVAILABLE)).singleElement()
            .satisfies(request -> assertThat(request.query()).contains("includeExclusive=true"));
        assertThat(lastRun().getAvailableStatus()).isEqualTo(SourceStatus.OK);
    }

    @Test
    void aChallengeTheOwnerJoinsMovesToTheTrackedOnesWithoutADuplicate() {
        synchronise();
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), joined()));
        GARMIN.respond(AVAILABLE, 200, list(upcoming()));

        synchronise();

        assertThat(service.reminders().block()).extracting(AvailableView::name).containsExactly("January Climb");
        assertThat(challenges.findAll().filter(c -> RUNNING.equals(c.getGarminUuid())).collectList().block())
            .singleElement().satisfies(challenge -> {
                assertThat(challenge.getState()).isEqualTo(ChallengeState.ACTIVE);
                assertThat(challenge.getSource()).isEqualTo(ChallengeSource.BADGE);
            });
    }

    @Test
    void aJoinedChallengeIsNotListedEvenWhileGarminStillOffersIt() {
        synchronise();
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), joined()));

        synchronise();

        assertThat(service.reminders().block()).extracting(AvailableView::name).containsExactly("January Climb");
    }

    @Test
    void aHiddenChallengeStaysHiddenAfterTheNextSynchronisationsAndCanBeRestored() {
        synchronise();
        long id = idOf(RUNNING);

        AvailableView hidden = service.hide(id).block();
        assertThat(hidden.hiddenAt()).isNotNull();
        synchronise();
        synchronise();

        AvailableChallenges listed = service.list().block();
        assertThat(listed.available()).extracting(AvailableView::name).containsExactly("January Climb");
        assertThat(listed.hidden()).extracting(AvailableView::name).containsExactly("December Walk");

        service.restore(id).block();

        assertThat(service.reminders().block()).extracting(AvailableView::name)
            .containsExactly("December Walk", "January Climb");
    }

    @Test
    void aSynchronisationThatReadTheRowBeforeItWasHiddenDoesNotBringItBack() {
        synchronise();
        long id = idOf(RUNNING);
        AvailableChallenge stale = rows.findById(id).block();

        service.hide(id).block();
        rows.save(stale.toBuilder().lastSeenAt(CLOCK.instant()).build()).block();

        assertThat(rows.findById(id).block().getHiddenAt()).isNotNull();
        service.restore(id).block();
        rows.save(rows.findById(id).block().toBuilder().hiddenAt(CLOCK.instant()).build()).block();
        assertThat(rows.findById(id).block().getHiddenAt()).isNull();
    }

    @Test
    void aChallengeThatDisappearsFromGarminsListIsNoLongerShownButAHiddenOneStaysHidden() {
        synchronise();
        service.hide(idOf(UPCOMING)).block();
        GARMIN.respond(AVAILABLE, 200, list());

        synchronise();

        AvailableChallenges listed = service.list().block();
        assertThat(listed.available()).isEmpty();
        assertThat(listed.hidden()).isEmpty();
        assertThat(rows.findAll().collectList().block()).hasSize(2)
            .filteredOn(row -> UPCOMING.equals(row.getGarminUuid()))
            .singleElement().satisfies(row -> {
                assertThat(row.isListed()).isFalse();
                assertThat(row.getHiddenAt()).isNotNull();
            });

        GARMIN.respond(AVAILABLE, 200, list(upcoming()));
        synchronise();

        assertThat(service.list().block().hidden()).extracting(AvailableView::name).containsExactly("January Climb");
    }

    @Test
    void aChallengeWhoseEndHasPassedIsNotListed() {
        GARMIN.respond(AVAILABLE, 200, list(available(RUNNING, "Old Walk", "challenge_old", "2026-11-01T00:00:00.0",
            "2026-11-30T23:59:59.0", 5, "300000.0")));

        synchronise();

        assertThat(service.reminders().block()).isEmpty();
    }

    @Test
    void aFailingReadChangesNothingAndNeverMakesJoinedChallengesLookGone() {
        synchronise();
        GARMIN.respond(AVAILABLE, 500, "{}");

        synchronise();

        assertThat(lastRun().getAvailableStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(lastRun().getAvailableErrorCode()).isEqualTo("UNAVAILABLE");
        assertThat(lastRun().getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(service.reminders().block()).extracting(AvailableView::name)
            .containsExactly("December Walk", "January Climb");
        assertThat(challenges.findAll().collectList().block()).singleElement()
            .satisfies(challenge -> assertThat(challenge.getState()).isEqualTo(ChallengeState.ACTIVE));
        assertThat(problems()).isEmpty();
    }

    @Test
    void twoFailedReadsRaiseTheWarningAndOneGoodReadClearsIt() {
        synchronise();
        GARMIN.respond(AVAILABLE, 403, "{}");
        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.AVAILABLE);
            assertThat(problem.problem()).isEqualTo(GarminProblem.REFUSED);
            assertThat(problem.code()).isEqualTo("FORBIDDEN");
            assertThat(problem.lastGoodRead()).isNotNull();
        });

        GARMIN.respond(AVAILABLE, 200, list(running()));
        synchronise();

        assertThat(problems()).isEmpty();
    }

    @Test
    void anUnreadableAnswerIsAChangedAnswerAndLeavesTheStoredListAlone() {
        synchronise();
        GARMIN.respond(AVAILABLE, 200, "{\"not\": \"a list\"}");
        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.AVAILABLE);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
        });
        assertThat(service.reminders().block()).hasSize(2);
        assertThat(lastRun().getStatus()).isEqualTo(SyncStatus.OK);
    }

    @Test
    void theListIsReadAtMostEverySixHours() {
        CLOCK.set(START);
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(START.plusHours(5));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(AVAILABLE)).hasSize(1);
        assertThat(lastRun().getAvailableStatus()).isNull();

        CLOCK.set(START.plusHours(6));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(AVAILABLE)).hasSize(2);
    }

    @Test
    void aFailedReadIsNotRetriedByTheNextSynchronisationsInsideTheInterval() {
        CLOCK.set(START);
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        GARMIN.respond(AVAILABLE, 404, "{}");
        CLOCK.set(START.plusHours(6));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        assertThat(lastRun().getAvailableStatus()).isEqualTo(SourceStatus.FAILED);
        int attempts = GARMIN.requests(AVAILABLE).size();

        CLOCK.set(START.plusHours(7));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(START.plusHours(11));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(AVAILABLE)).hasSize(attempts);
        assertThat(lastRun().getAvailableStatus()).isNull();

        CLOCK.set(START.plusHours(12));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(AVAILABLE)).hasSize(attempts + 1);
    }

    @Test
    void aRefusalStopsTheReadOfTheList() {
        GARMIN.respond(NON_COMPLETED, 429, "{}");

        synchronise();

        assertThat(GARMIN.requests(AVAILABLE)).isEmpty();
        assertThat(lastRun().getAvailableStatus()).isEqualTo(SourceStatus.SKIPPED);
        assertThat(problems()).isEmpty();
    }

    @Test
    void theApiListsHidesAndRestores() {
        synchronise();
        long id = idOf(RUNNING);

        client.get().uri("/api/available-challenges").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.available.length()").isEqualTo(2)
            .jsonPath("$.available[0].name").isEqualTo("December Walk")
            .jsonPath("$.available[0].phase").isEqualTo("RUNNING")
            .jsonPath("$.hidden.length()").isEqualTo(0);
        client.post().uri("/api/available-challenges/{id}/hide", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.hiddenAt").isNotEmpty();
        client.get().uri("/api/available-challenges").exchange()
            .expectBody()
            .jsonPath("$.available.length()").isEqualTo(1)
            .jsonPath("$.hidden[0].name").isEqualTo("December Walk");
        client.post().uri("/api/available-challenges/{id}/restore", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.hiddenAt").isEmpty();
        client.post().uri("/api/available-challenges/{id}/hide", 99999).exchange().expectStatus().isNotFound();
        client.post().uri("/api/available-challenges/{id}/restore", 99999).exchange().expectStatus().isNotFound();
    }

    /** Every run starts seven hours after the previous one: past the read interval, and the frozen clock moves on. */
    private void synchronise() {
        CLOCK.set(START.plusHours(SIX_HOURS_AND_A_BIT * runCount++));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    private long idOf(String uuid) {
        return rows.findAll().filter(row -> uuid.equals(row.getGarminUuid())).blockFirst().getId();
    }

    private SyncRun lastRun() {
        return runs.findFirstByOrderByStartedAtDesc().block();
    }

    private List<SourceProblem> problems() {
        return queries.syncState().block().problems();
    }

    private static String running() {
        return available(RUNNING, "December Walk", "challenge_total_step_300k_2026_12", "2026-12-01T00:00:00.0",
            "2026-12-31T23:59:59.0", 5, "300000.0");
    }

    private static String upcoming() {
        return available(UPCOMING, "January Climb", "challenge_activities_10_2027_01", "2027-01-01T00:00:00.0",
            "2027-01-31T23:59:59.0", 3, "10.0");
    }

    private static String joined() {
        return GarminSamples.challenge(RUNNING, "December Walk", "challenge_total_step_300k_2026_12", 4,
            "2026-12-01T00:00:00.0", "2026-12-31T23:59:59.0", 5, "300000.0", "1000.0", null, "[4]");
    }
}
