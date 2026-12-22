package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.BADGES_AVAILABLE;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.BADGES_EARNED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.AVAILABLE;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.badge;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.badgeDetailPath;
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
 * Streaks and badges (docs/domain/badges.md): which badges are offered, that the owner chooses which ones to follow,
 * what a read costs, and that a failing read never touches the challenges. All numbers are illustrative.
 */
class BadgeIT extends IntegrationTest {

    private static final long WALK = 101;
    private static final long YOGA = 102;
    private static final long SLEEP = 201;
    private static final long WELL_RESTED = 301;
    private static final long CHALLENGE_DUPLICATE = 302;
    private static final long HOURS_BETWEEN_RUNS = 25;

    @Autowired
    private SyncService sync;
    @Autowired
    private BadgeService service;
    @Autowired
    private BadgeRepository rows;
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
        GARMIN.respond(BADGES_AVAILABLE, 200, list(
            badge(WALK, "walk_30_days_goal", "Thirty Days Walking", "[4]", "30.0", "12.0", 0),
            badge(YOGA, "yoga_100_times", "Hundred Yoga Sessions", "[4]", "100.0", "40.0", 0),
            badge(WELL_RESTED, "wellness_sleep_8hr", "Well Rested", "[1]", "null", "0.0", 0),
            badge(CHALLENGE_DUPLICATE, "challenge_total_step_300k_2026_12", "December Steps", "[4]", "300000.0", "5.0", 0)));
        GARMIN.respond(BADGES_EARNED, 200, list(
            badge(SLEEP, "sleep_30_days", "Thirty Good Nights", "[3, 4]", "30.0", "30.0", 2),
            badge(WELL_RESTED + 1, "activity_sleep_100_score", "Mythical Sleep", "[1]", "1.0", "1.0", 1)));
        GARMIN.respond(badgeDetailPath(SLEEP), 200, badge(SLEEP, "sleep_30_days", "Thirty Good Nights", "[3, 4]", "30.0", "9.0", 2));
    }

    @Test
    void offersOnlyBadgesWithATargetAndProgressAndTheEarnedRepeatableOnesWithoutOne() {
        synchronise();

        BadgeList listed = service.list().block();
        assertThat(listed.tracked()).isEmpty();
        assertThat(listed.hidden()).isEmpty();
        assertThat(listed.candidates()).extracting(BadgeView::name)
            .containsExactly("Hundred Yoga Sessions", "Thirty Days Walking", "Thirty Good Nights");
        BadgeView yoga = listed.candidates().getFirst();
        assertThat(yoga.percent()).isEqualTo(40);
        assertThat(yoga.remaining()).isEqualByComparingTo("60");
        assertThat(yoga.unit()).isEqualTo(ChallengeUnit.DAYS);
        BadgeView sleep = listed.candidates().getLast();
        assertThat(sleep.repeatable()).isTrue();
        assertThat(sleep.earnedNumber()).isEqualTo(2);
        assertThat(sleep.progress()).isNull();
        assertThat(sleep.percent()).isNull();
        assertThat(GARMIN.requests(BADGES_AVAILABLE).getFirst().query()).contains("showExclusiveBadge=true");
        assertThat(GARMIN.requests(badgeDetailPath(SLEEP))).isEmpty();
        assertThat(lastRun().getBadgeProgressStatus()).isEqualTo(SourceStatus.OK);
    }

    @Test
    void anEarnedBadgeGetsItsCurrentProgressOnceItIsFollowedAndAvailableOnesNeedNoDetail() {
        synchronise();
        service.track(idOf(SLEEP)).block();
        service.track(idOf(WALK)).block();

        synchronise();

        BadgeList listed = service.list().block();
        assertThat(listed.tracked()).extracting(BadgeView::name).containsExactly("Thirty Days Walking", "Thirty Good Nights");
        assertThat(listed.tracked().getLast().progress()).isEqualByComparingTo("9");
        assertThat(listed.tracked().getLast().percent()).isEqualTo(30);
        assertThat(GARMIN.requests(badgeDetailPath(SLEEP))).singleElement()
            .satisfies(request -> assertThat(request.query()).contains("followingLimit=7"));
        assertThat(GARMIN.requests().stream().filter(request -> request.path().contains("/detail/")).count()).isEqualTo(1);
        assertThat(service.reported().block()).extracting(BadgeView::name)
            .containsExactly("Thirty Days Walking", "Thirty Good Nights");
    }

    @Test
    void hidingIsForGoodAndStopsFollowingAndAnUntrackedBadgeIsOfferedAgain() {
        synchronise();
        long yoga = idOf(YOGA);
        service.track(yoga).block();
        service.hide(yoga).block();
        service.track(idOf(WALK)).block();
        service.untrack(idOf(WALK)).block();

        synchronise();
        synchronise();

        BadgeList listed = service.list().block();
        assertThat(listed.hidden()).extracting(BadgeView::name).containsExactly("Hundred Yoga Sessions");
        assertThat(listed.hidden().getFirst().trackedAt()).isNull();
        assertThat(listed.tracked()).isEmpty();
        assertThat(listed.candidates()).extracting(BadgeView::name).contains("Thirty Days Walking");

        service.restore(yoga).block();
        assertThat(service.list().block().candidates()).extracting(BadgeView::name).contains("Hundred Yoga Sessions");
    }

    @Test
    void aBadgeGarminNoLongerListsIsNotShownButKeepsTheDecision() {
        synchronise();
        service.track(idOf(WALK)).block();
        GARMIN.respond(BADGES_AVAILABLE, 200, list());

        synchronise();

        assertThat(service.list().block().tracked()).isEmpty();
        assertThat(rows.findAll().filter(row -> row.getGarminBadgeId() == WALK).blockFirst())
            .satisfies(row -> {
                assertThat(row.isListed()).isFalse();
                assertThat(row.getTrackedAt()).isNotNull();
            });
    }

    @Test
    void theListsAreReadAtMostOnceADay() {
        CLOCK.set(START);
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(START.plusHours(19));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(BADGES_AVAILABLE)).hasSize(1);
        assertThat(lastRun().getBadgeProgressStatus()).isNull();

        CLOCK.set(START.plusHours(20));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(BADGES_AVAILABLE)).hasSize(2);
    }

    @Test
    void aFailingReadChangesNothingAndNeverFailsTheRun() {
        synchronise();
        GARMIN.respond(BADGES_EARNED, 500, "{}");

        synchronise();

        assertThat(lastRun().getBadgeProgressStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(lastRun().getBadgeProgressErrorCode()).isEqualTo("UNAVAILABLE");
        assertThat(lastRun().getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(service.list().block().candidates()).hasSize(3);
        assertThat(challenges.findAll().collectList().block()).singleElement()
            .satisfies(challenge -> assertThat(challenge.getState()).isEqualTo(ChallengeState.ACTIVE));
        assertThat(problems()).isEmpty();
    }

    @Test
    void twoFailedReadsRaiseTheWarningAndOneGoodReadClearsIt() {
        synchronise();
        GARMIN.respond(BADGES_AVAILABLE, 403, "{}");
        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.BADGE_PROGRESS);
            assertThat(problem.problem()).isEqualTo(GarminProblem.REFUSED);
            assertThat(problem.code()).isEqualTo("FORBIDDEN");
            assertThat(problem.affectsLists()).isFalse();
        });

        GARMIN.respond(BADGES_AVAILABLE, 200, list());
        synchronise();

        assertThat(problems()).isEmpty();
    }

    @Test
    void aRefusalOfTheChallengesStopsTheReadOfTheBadges() {
        GARMIN.respond(NON_COMPLETED, 429, "{}");

        synchronise();

        assertThat(GARMIN.requests(BADGES_AVAILABLE)).isEmpty();
        assertThat(lastRun().getBadgeProgressStatus()).isEqualTo(SourceStatus.SKIPPED);
    }

    @Test
    void aRefusalOfTheListOfChallengesNotJoinedStopsTheReadOfTheBadges() {
        GARMIN.respond(AVAILABLE, 429, "{}");

        synchronise();

        assertThat(GARMIN.requests(BADGES_AVAILABLE)).isEmpty();
        assertThat(lastRun().getBadgeProgressStatus()).isEqualTo(SourceStatus.SKIPPED);
        assertThat(lastRun().getAvailableStatus()).isEqualTo(SourceStatus.FAILED);
    }

    @Test
    void aBadgeTheDatabaseRefusesFailsTheReadOnlyAndLeavesNothingHalfWritten() {
        synchronise();
        GARMIN.respond(BADGES_AVAILABLE, 200, list(
            badge(WALK, "walk_30_days_goal", "Thirty Days Walking", "[4]", "30.0", "13.0", 0),
            badge(YOGA, "yoga_100_times", "Hundred Yoga Sessions", "[4]", "100.0", "41.0", 0),
            badge(WELL_RESTED, "never_fits", "Too Big", "[4]", "10000000000000000.0", "1.0", 0)));

        synchronise();

        assertThat(lastRun().getBadgeProgressStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(lastRun().getBadgeProgressErrorCode()).isEqualTo(BadgeRead.INTERNAL);
        assertThat(lastRun().getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(service.list().block().candidates()).extracting(BadgeView::progress)
            .filteredOn(progress -> progress != null).extracting(java.math.BigDecimal::intValue)
            .containsExactlyInAnyOrder(12, 40);
        assertThat(rows.findAll().filter(row -> row.getGarminBadgeId() == WELL_RESTED).count().block()).isZero();
        assertThat(challenges.findAll().collectList().block()).hasSize(1);
    }

    @Test
    void theApiListsFollowsHidesAndRestores() {
        synchronise();
        long id = idOf(YOGA);

        client.get().uri("/api/badges").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.candidates.length()").isEqualTo(3)
            .jsonPath("$.candidates[0].name").isEqualTo("Hundred Yoga Sessions")
            .jsonPath("$.candidates[0].percent").isEqualTo(40)
            .jsonPath("$.tracked.length()").isEqualTo(0);
        client.post().uri("/api/badges/{id}/track", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.trackedAt").isNotEmpty();
        client.post().uri("/api/badges/{id}/untrack", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.trackedAt").isEmpty();
        client.post().uri("/api/badges/{id}/hide", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.hiddenAt").isNotEmpty();
        client.post().uri("/api/badges/{id}/restore", id).exchange()
            .expectStatus().isOk()
            .expectBody().jsonPath("$.hiddenAt").isEmpty();
        client.post().uri("/api/badges/{id}/track", 99999).exchange().expectStatus().isNotFound();
        client.post().uri("/api/badges/{id}/hide", 99999).exchange().expectStatus().isNotFound();
    }

    /** Every run starts 25 hours after the previous one: past the read interval, and the frozen clock moves on. */
    private void synchronise() {
        CLOCK.set(START.plusHours(HOURS_BETWEEN_RUNS * runCount++));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    private long idOf(long garminBadgeId) {
        return rows.findAll().filter(row -> row.getGarminBadgeId() == garminBadgeId).blockFirst().getId();
    }

    private SyncRun lastRun() {
        return runs.findFirstByOrderByStartedAtDesc().block();
    }

    private List<SourceProblem> problems() {
        return queries.syncState().block().problems();
    }
}
