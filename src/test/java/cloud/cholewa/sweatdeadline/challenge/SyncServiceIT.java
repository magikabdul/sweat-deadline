package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.BADGE;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.ONE_TIME_UUID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.RUN_UUID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.STEPS_UUID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.ACTIVE_AD_HOC;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.PODIUM_UUID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.PREVIOUS_AD_HOC;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.WEEKLY_ID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.podium;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.weekly;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.weeklyRace;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL_UUID;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.oneTime;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.run;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.virtual;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.garmin.GarminConnection;
import cloud.cholewa.sweatdeadline.garmin.GarminTokenService;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.GarminStub;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import reactor.core.publisher.Mono;

class SyncServiceIT extends IntegrationTest {

    private static final String ACCESS_1 = GarminSamples.jwt(Instant.parse("2026-12-11T05:00:00Z"), "access-1");

    @Autowired
    private SyncService sync;
    @Autowired
    private ChallengeRepository challenges;
    @Autowired
    private ChallengeSnapshotRepository snapshots;
    @Autowired
    private SyncRunRepository runs;
    @Autowired
    private ChallengeQueryService queries;
    @Autowired
    private GarminTokenService tokens;

    @BeforeEach
    void tokenEndpoint() {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(ACCESS_1, "cmVmcmVzaC0x"));
        GARMIN.respond(VIRTUAL, 200, list());
    }

    @Test
    void firstImportStoresChallengesAndSnapshotsWithoutAJoinDate() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), run("20000.0", null), oneTime(null)));
        GARMIN.respond(VIRTUAL, 200, list(virtual("1200.0", null)));

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(result.getBadgeStatus()).isEqualTo(SourceStatus.OK);
        assertThat(result.getVirtualStatus()).isEqualTo(SourceStatus.OK);
        assertThat(result.getChallenges()).isEqualTo(4);
        // the one-time challenge has not started yet (12-13 December): no snapshot
        assertThat(result.getSnapshots()).isEqualTo(3);
        List<Challenge> stored = challenges.findAll().collectList().block();
        assertThat(stored).hasSize(4).allSatisfy(c -> {
            assertThat(c.getState()).isEqualTo(ChallengeState.ACTIVE);
            assertThat(c.getJoinedSeenAt()).isNull();
        });
        Challenge steps = challenge(ChallengeSource.BADGE, STEPS_UUID);
        assertThat(steps.getUnit()).isEqualTo(ChallengeUnit.STEPS);
        assertThat(steps.getKind()).isEqualTo(ChallengeKind.CUMULATIVE);
        assertThat(steps.getGoal()).isEqualByComparingTo("300000");
        assertThat(steps.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(steps.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        Challenge oneTime = challenge(ChallengeSource.BADGE, ONE_TIME_UUID);
        assertThat(oneTime.getKind()).isEqualTo(ChallengeKind.ONE_TIME);
        assertThat(oneTime.getGoal()).isNull();
        Challenge climb = challenge(ChallengeSource.VIRTUAL, VIRTUAL_UUID);
        assertThat(climb.getUnit()).isEqualTo(ChallengeUnit.ELEVATION_M);
        assertThat(climb.getStartDate()).isNull();
        // the bootstrap tokens were refreshed once before the first read, and the new access token was used
        assertThat(GARMIN.requests(TOKEN)).hasSize(1);
        assertThat(GARMIN.requests(TOKEN).getFirst().body()).contains("grant_type=refresh_token");
        assertThat(GARMIN.requests(NON_COMPLETED).getFirst().authorization()).isEqualTo("Bearer " + ACCESS_1);
        assertThat(GARMIN.requests(NON_COMPLETED).getFirst().query()).isEqualTo("start=1&limit=100&includeExclusive=true");
    }

    @Test
    void laterRunsDetectNewlyJoinedChallengesAndDailyProgress() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 10, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("82000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("83000.0", null), run("5000.0", null)));
        synchronise();
        at(2026, 12, 11, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("95000.0", null), run("12000.0", "2026-12-11T19:30:00.0")));
        synchronise();

        DayChanges first = queries.day(LocalDate.of(2026, 12, 10)).block();
        DayProgress firstSteps = entry(first, STEPS_UUID).progress();
        assertThat(firstSteps.quality()).isEqualTo(DeltaQuality.PARTIAL);
        assertThat(firstSteps.delta()).isEqualByComparingTo("7000");
        assertThat(first.joined()).isEmpty();

        DayChanges second = queries.day(LocalDate.of(2026, 12, 11)).block();
        assertThat(entry(second, STEPS_UUID).progress().quality()).isEqualTo(DeltaQuality.COMPLETE);
        assertThat(entry(second, STEPS_UUID).progress().delta()).isEqualByComparingTo("13000");
        assertThat(entry(second, RUN_UUID).progress().quality()).isEqualTo(DeltaQuality.PARTIAL);
        assertThat(second.joined()).extracting(ChallengeView::name).containsExactly("Run 50 Miles in December");
        assertThat(second.earned()).extracting(ChallengeView::name).containsExactly("Run 50 Miles in December");
        assertThat(second.syncRuns()).hasSize(2).allSatisfy(r -> assertThat(r.status()).isEqualTo(SyncStatus.OK));
    }

    @Test
    void anEndedChallengeTakesItsFinalValueFromTheCompletedListOnItsLastDay() {
        at(2026, 12, 30, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("280000.0", null)));
        synchronise();
        at(2026, 12, 31, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("290000.0", null)));
        synchronise();
        at(2027, 1, 1, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list());
        String older = GarminSamples.challenge("0000000000000000000000000000000a", "November Steps", "k", 4,
            "2026-11-01T00:00:00.0", "2026-11-30T23:59:59.0", 5, "300000.0", "310000.0", "2026-11-28T10:00:00.0", "[4]");
        String oldest = older.replace("0000000000000000000000000000000a", "0000000000000000000000000000000b");
        GARMIN.enqueue(COMPLETED, 200, list(oldest, older));
        GARMIN.enqueue(COMPLETED, 200, list(steps("301000.0", "2026-12-31T23:10:00.0")));

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(GARMIN.requests(COMPLETED)).extracting(GarminStub.Request::query)
            .containsExactly("start=1&limit=2&includeExclusive=true", "start=3&limit=2&includeExclusive=true");
        Challenge steps = challenge(ChallengeSource.BADGE, STEPS_UUID);
        assertThat(steps.getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(steps.getFinalSource()).isEqualTo(FinalSource.COMPLETED);
        assertThat(steps.getEarnedAt()).isEqualTo(LocalDateTime.of(2026, 12, 31, 23, 10));
        DayProgress lastDay = entry(queries.day(LocalDate.of(2026, 12, 31)).block(), STEPS_UUID).progress();
        assertThat(lastDay.progress()).isEqualByComparingTo("301000");
        assertThat(lastDay.delta()).isEqualByComparingTo("21000");
        assertThat(lastDay.quality()).isEqualTo(DeltaQuality.COMPLETE);
        assertThat(queries.day(LocalDate.of(2027, 1, 1)).block().challenges()).isEmpty();
        assertThat(queries.current().block()).isEmpty();
    }

    @Test
    void aChallengeGoneBeforeItsEndAndUnknownToGarminIsLeft() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), run("20000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("80000.0", null)));
        GARMIN.respond(COMPLETED, 200, list());

        assertThat(synchronise().getStatus()).isEqualTo(SyncStatus.OK);

        Challenge run = challenge(ChallengeSource.BADGE, RUN_UUID);
        assertThat(run.getState()).isEqualTo(ChallengeState.LEFT);
        assertThat(run.getFinalSource()).isNull();
        assertThat(GARMIN.requests(BADGE + RUN_UUID)).hasSize(1);
    }

    @Test
    void theSingleChallengeEndpointSuppliesAFinalValueTheCompletedListLacks() {
        at(2026, 12, 31, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(run("70000.0", null)));
        synchronise();
        at(2027, 1, 1, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(COMPLETED, 200, list());
        GARMIN.respond(BADGE + RUN_UUID, 200, run("72000.0", null));

        synchronise();

        Challenge run = challenge(ChallengeSource.BADGE, RUN_UUID);
        assertThat(run.getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(run.getFinalSource()).isEqualTo(FinalSource.DETAIL);
        assertThat(latest(run).getProgress()).isEqualByComparingTo("72000");
        assertThat(latest(run).getProgressDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(ProgressCalculator.pace(run, latest(run).getProgress(), LocalDate.of(2027, 1, 1)).status())
            .isEqualTo(PaceStatus.MISSED);
    }

    @Test
    void anEndedChallengeFoundNowhereKeepsItsLastReading() {
        at(2026, 12, 31, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(run("70000.0", null)));
        synchronise();
        at(2027, 1, 1, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(COMPLETED, 200, list());

        synchronise();

        Challenge run = challenge(ChallengeSource.BADGE, RUN_UUID);
        assertThat(run.getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(run.getFinalSource()).isEqualTo(FinalSource.LAST_SNAPSHOT);
        assertThat(latest(run).getProgress()).isEqualByComparingTo("70000");
    }

    @Test
    void anUnreadableCompletedListLeavesVanishedChallengesUntouched() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(COMPLETED, 503, "{}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(result.getErrorCode()).isEqualTo("UNAVAILABLE");
        assertThat(challenge(ChallengeSource.BADGE, STEPS_UUID).getState()).isEqualTo(ChallengeState.ACTIVE);
    }

    @Test
    void aFailedReadIsNeverShownAsZeroProgress() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 500, "{}");
        SyncRun failedDay = synchronise();
        at(2026, 12, 12, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null)));
        synchronise();

        assertThat(failedDay.getStatus()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(failedDay.getBadgeStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(failedDay.getVirtualStatus()).isEqualTo(SourceStatus.OK);
        assertThat(challenge(ChallengeSource.BADGE, STEPS_UUID).getState()).isEqualTo(ChallengeState.ACTIVE);
        DayProgress missing = entry(queries.day(LocalDate.of(2026, 12, 11)).block(), STEPS_UUID).progress();
        assertThat(missing.quality()).isEqualTo(DeltaQuality.NO_DATA);
        assertThat(missing.delta()).isNull();
        DayProgress after = entry(queries.day(LocalDate.of(2026, 12, 12)).block(), STEPS_UUID).progress();
        // today, still open, and counting from a reading two days back
        assertThat(after.quality()).isEqualTo(DeltaQuality.IN_PROGRESS);
        assertThat(after.includesEarlierDays()).isTrue();
        assertThat(after.baseDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(after.delta()).isEqualByComparingTo("24000");
    }

    @Test
    void aDayWhoseEveningRunFailedIsNotReportedAsComplete() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 10, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("82000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("83000.0", null)));
        synchronise();
        at(2026, 12, 11, 23, 45);
        GARMIN.respond(NON_COMPLETED, 500, "{}");
        synchronise();
        at(2026, 12, 12, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null)));
        synchronise();
        at(2026, 12, 12, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("105000.0", null)));
        synchronise();
        at(2026, 12, 13, 10, 0);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("107000.0", null)));
        synchronise();

        DayProgress closed = entry(queries.day(LocalDate.of(2026, 12, 10)).block(), STEPS_UUID).progress();
        assertThat(closed.closed()).isTrue();

        DayProgress notClosed = entry(queries.day(LocalDate.of(2026, 12, 11)).block(), STEPS_UUID).progress();
        assertThat(notClosed.quality()).isEqualTo(DeltaQuality.NOT_CLOSED);
        assertThat(notClosed.closed()).isFalse();
        assertThat(notClosed.fullDay()).isFalse();
        assertThat(notClosed.delta()).isEqualByComparingTo("1000");
        assertThat(notClosed.endAt()).isEqualTo(Instant.parse("2026-12-11T05:40:00Z"));

        DayProgress next = entry(queries.day(LocalDate.of(2026, 12, 12)).block(), STEPS_UUID).progress();
        assertThat(next.quality()).isEqualTo(DeltaQuality.SPANS_DAYS);
        assertThat(next.fullDay()).isFalse();
        assertThat(next.includesEarlierDays()).isTrue();
        assertThat(next.baseDate()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(next.baseAt()).isEqualTo(Instant.parse("2026-12-11T05:40:00Z"));
        assertThat(next.delta()).isEqualByComparingTo("22000");

        DayProgress today = entry(queries.day(LocalDate.of(2026, 12, 13)).block(), STEPS_UUID).progress();
        assertThat(today.quality()).isEqualTo(DeltaQuality.IN_PROGRESS);
        assertThat(today.includesEarlierDays()).isFalse();
        assertThat(today.delta()).isEqualByComparingTo("2000");
    }

    @Test
    void aReadingAfterTheEveningCronOrAFinalValueClosesTheDay() {
        at(2026, 12, 30, 22, 0);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("280000.0", null)));
        synchronise();
        at(2026, 12, 30, 23, 50);
        synchronise();
        at(2027, 1, 1, 6, 40);
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(COMPLETED, 200, list(steps("301000.0", "2026-12-31T23:10:00.0")));
        synchronise();

        List<ChallengeSnapshot> stored = snapshots.findByChallengeIdOrderBySyncedAt(
            challenge(ChallengeSource.BADGE, STEPS_UUID).getId()).collectList().block();
        assertThat(stored).extracting(ChallengeSnapshot::isClosesDay).containsExactly(false, true, true);
        DayProgress lastDay = entry(queries.day(LocalDate.of(2026, 12, 31)).block(), STEPS_UUID).progress();
        assertThat(lastDay.closed()).isTrue();
        assertThat(lastDay.quality()).isEqualTo(DeltaQuality.COMPLETE);
        assertThat(lastDay.fullDay()).isTrue();
    }

    @Test
    void dataIsStaleWhenOnlyTheVirtualListCouldBeReadForTooLong() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 11, 6, 40);
        GARMIN.respond(NON_COMPLETED, 500, "{}");
        assertThat(synchronise().getStatus()).isEqualTo(SyncStatus.PARTIAL);

        SyncState state = queries.syncState().block();

        assertThat(state.stale()).isTrue();
        assertThat(state.lastRun().status()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(state.lastSuccessfulRun().startedAt()).isEqualTo(Instant.parse("2026-12-10T05:40:00Z"));
        assertThat(queries.stale().block()).isTrue();
    }

    @Test
    void forbiddenStopsTheRunWithoutFurtherRequests() {
        GARMIN.respond(NON_COMPLETED, 403, "{}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo("FORBIDDEN");
        assertThat(result.getVirtualStatus()).isEqualTo(SourceStatus.SKIPPED);
        assertThat(GARMIN.requests(NON_COMPLETED)).hasSize(1);
        assertThat(GARMIN.requests(VIRTUAL)).isEmpty();
        assertThat(tokens.connection().block().state()).isEqualTo(GarminConnection.State.READY);
    }

    @Test
    void rateLimitingIsNotRetried() {
        GARMIN.respond(NON_COMPLETED, 429, "{}");

        SyncRun result = synchronise();

        assertThat(result.getErrorCode()).isEqualTo("RATE_LIMITED");
        assertThat(GARMIN.requests()).hasSize(3); // one refresh, the watch check, one read
    }

    @Test
    void a401IsFollowedByOneRefreshAndOneRepeat() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        at(2026, 12, 10, 12, 0);
        GARMIN.enqueue(NON_COMPLETED, 401, "{}");
        String access2 = GarminSamples.jwt(Instant.parse("2026-12-11T12:00:00Z"), "access-2");
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(access2, "cmVmcmVzaC0y"));

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(GARMIN.requests(TOKEN)).hasSize(2);
        assertThat(GARMIN.requests(NON_COMPLETED)).extracting(GarminStub.Request::authorization)
            .containsExactly("Bearer " + ACCESS_1, "Bearer " + ACCESS_1, "Bearer " + access2);
        assertThat(GARMIN.requests(TOKEN).getLast().body()).contains("refresh_token=cmVmcmVzaC0x");
    }

    @Test
    void a401AfterARefreshMeansTheOwnerMustLogInAgain() {
        GARMIN.respond(NON_COMPLETED, 401, "{}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo("LOGIN_REQUIRED");
        GarminConnection connection = tokens.connection().block();
        assertThat(connection.state()).isEqualTo(GarminConnection.State.LOGIN_REQUIRED);
        assertThat(connection.loginNeeded()).isTrue();

        int requests = GARMIN.requests().size();
        SyncRun next = synchronise();
        assertThat(next.getErrorCode()).isEqualTo("LOGIN_REQUIRED");
        assertThat(GARMIN.requests()).hasSize(requests);
    }

    @Test
    void aRefusedRefreshMarksTheChainAndReadsNothing() {
        GARMIN.respond(TOKEN, 400, "{\"error\":\"invalid_grant\"}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo("LOGIN_REQUIRED");
        assertThat(result.getVirtualStatus()).isEqualTo(SourceStatus.SKIPPED);
        assertThat(GARMIN.requests(NON_COMPLETED)).isEmpty();
        assertThat(tokens.connection().block().reason()).contains("refused the refresh token");
    }

    @Test
    void anUnreadableResponseFailsTheSource() {
        GARMIN.respond(NON_COMPLETED, 200, "{\"not\": \"a list\"}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(result.getErrorCode()).isEqualTo("BAD_RESPONSE");
    }

    @Test
    void onlyOneSynchronisationRunsAtATime() {
        GARMIN.enqueue(NON_COMPLETED, 200, list(steps("75000.0", null)), Duration.ofMillis(800));
        Mono<SyncRun> slow = sync.synchronise(SyncTrigger.SCHEDULED).cache();
        slow.subscribe();
        waitUntilRunning();

        Mono<SyncRun> second = sync.synchronise(SyncTrigger.SCHEDULED);
        Mono<SyncRun> manual = sync.start(SyncTrigger.MANUAL);
        assertThatThrownBy(second::block).isInstanceOf(SyncRejectedException.class);
        assertThatThrownBy(manual::block).isInstanceOf(SyncRejectedException.class);
        assertThat(slow.block().getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(sync.isRunning()).isFalse();
    }

    @Test
    void aCallerThatGoesAwayWhileTheRunStartsBlocksNothing() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        for (int attempt = 0; attempt < 20; attempt++) {
            CLOCK.set(START.plusMinutes(11L * attempt));
            reactor.core.Disposable caller = sync.start(SyncTrigger.MANUAL).subscribe();
            long deadline = System.currentTimeMillis() + 2000;
            while (!sync.isRunning() && !caller.isDisposed() && System.currentTimeMillis() < deadline) {
                Thread.onSpinWait();
            }
            caller.dispose();
            awaitIdle();
        }

        CLOCK.set(START.plusHours(6));
        assertThat(synchronise().getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(runs.findByStatus(SyncStatus.RUNNING).collectList().block()).isEmpty();
    }

    @Test
    void anOnDemandRunIsRejectedSoonAfterThePreviousOne() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        synchronise();
        at(2026, 12, 10, 6, 45);

        assertThatThrownBy(() -> sync.start(SyncTrigger.MANUAL).block())
            .isInstanceOfSatisfying(SyncRejectedException.class,
                e -> assertThat(e.getNotBefore()).isEqualTo(Instant.parse("2026-12-10T05:50:00Z")));
    }

    @Test
    void runsLeftRunningByAStoppedApplicationAreClosed() {
        runs.save(SyncRun.builder().trigger(SyncTrigger.SCHEDULED).startedAt(CLOCK.instant()).status(SyncStatus.RUNNING).build())
            .block();

        assertThat(sync.closeInterrupted().block()).isEqualTo(1L);

        assertThat(runs.findFirstByOrderByStartedAtDesc().block().getErrorCode()).isEqualTo("INTERRUPTED");
    }

    @Test
    void aListAnsweredWithoutABodyLeavesTheChallengesUntouched() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), run("20000.0", null)));
        synchronise();
        at(2026, 12, 10, 23, 45);
        GARMIN.respond(NON_COMPLETED, 200, "");

        SyncRun result = synchronise();

        assertThat(result.getBadgeStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(challenge(ChallengeSource.BADGE, STEPS_UUID).getState()).isEqualTo(ChallengeState.ACTIVE);
        assertThat(challenge(ChallengeSource.BADGE, RUN_UUID).getState()).isEqualTo(ChallengeState.ACTIVE);
        assertThat(GARMIN.requests(COMPLETED)).isEmpty();
    }

    @Test
    void aChallengePastItsEndDateLeavesTheCurrentListBeforeTheNextSync() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), oneTime(null)));
        synchronise();
        at(2026, 12, 14, 0, 30);

        List<ChallengeView> current = queries.current().block();
        List<ChallengeView> month = queries.month(java.time.YearMonth.of(2026, 12)).block();

        Challenge oneTime = challenge(ChallengeSource.BADGE, ONE_TIME_UUID);
        assertThat(oneTime.getState()).isEqualTo(ChallengeState.ACTIVE);
        assertThat(current).extracting(ChallengeView::id).doesNotContain(oneTime.getId());
        assertThat(current).extracting(ChallengeView::id).contains(challenge(ChallengeSource.BADGE, STEPS_UUID).getId());
        assertThat(month).extracting(ChallengeView::id).contains(oneTime.getId());
    }

    @Test
    void theWeeklyStepChallengeIsStoredWithTheOwnersOwnTotal() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(26632));

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(result.getAdHocStatus()).isEqualTo(SourceStatus.OK);
        Challenge weekly = challenge(ChallengeSource.AD_HOC, WEEKLY_ID);
        assertThat(weekly.getName()).isEqualTo("Weekly 40K steps");
        assertThat(weekly.getUnit()).isEqualTo(ChallengeUnit.STEPS);
        assertThat(weekly.getGoal()).isEqualByComparingTo("40000");
        assertThat(weekly.getStartDate()).isEqualTo(LocalDate.of(2026, 12, 7));
        assertThat(weekly.getEndDate()).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(latest(weekly).getProgress()).isEqualByComparingTo("26632");
        assertThat(queries.current().block()).extracting(ChallengeView::id).contains(weekly.getId());
    }

    @Test
    void theWeeklyStepChallengeIsJudgedByTheOwnersPlaceNotByItsStepCount() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(41000));
        synchronise();

        ChallengeView onPodium = weeklyView();
        assertThat(onPodium.goal()).isNull();
        assertThat(onPodium.percent()).isNull();
        assertThat(onPodium.pace().status()).isEqualTo(PaceStatus.ON_TRACK);
        assertThat(onPodium.standing().rank()).isEqualTo(2);
        assertThat(onPodium.standing().gap()).isEqualByComparingTo("13000");

        at(2026, 12, 10, 21, 0);
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(27000));
        synchronise();

        ChallengeView below = weeklyView();
        assertThat(below.pace().status()).isEqualTo(PaceStatus.BEHIND);
        assertThat(below.standing().rank()).isEqualTo(4);
        assertThat(below.standing().onPodium()).isFalse();
        assertThat(below.standing().gap()).isEqualByComparingTo("1000");
    }

    private ChallengeView weeklyView() {
        return queries.one(challenge(ChallengeSource.AD_HOC, WEEKLY_ID).getId()).block();
    }

    @Test
    void theWeeklyStepChallengeIsHiddenOnceStepsPodiumIsEarned() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), podium(null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(26632));
        synchronise();
        Challenge weekly = challenge(ChallengeSource.AD_HOC, WEEKLY_ID);
        assertThat(queries.current().block()).extracting(ChallengeView::id).contains(weekly.getId());

        at(2026, 12, 10, 21, 0);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), podium("2026-12-10T19:00:00.0")));
        synchronise();

        assertThat(queries.current().block()).extracting(ChallengeView::id).doesNotContain(weekly.getId());
        assertThat(queries.day(LocalDate.of(2026, 12, 10)).block().challenges())
            .extracting(e -> e.challenge().id()).doesNotContain(weekly.getId());
    }

    @Test
    void anEarnedStepsPodiumThatLeftTheJoinedListStillHidesTheWeeklyChallenge() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), podium("2026-12-08T19:00:00.0")));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(26632));
        synchronise();
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(COMPLETED, 200, list(podium("2026-12-08T19:00:00.0")));
        at(2026, 12, 10, 21, 0);
        synchronise();

        assertThat(challenge(ChallengeSource.BADGE, PODIUM_UUID).getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(queries.current().block()).extracting(ChallengeView::id)
            .doesNotContain(challenge(ChallengeSource.AD_HOC, WEEKLY_ID).getId());
    }

    @Test
    void aFailedWeeklyReadLeavesTheOtherListsAndMakesTheRunPartial() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 500, "{}");

        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.PARTIAL);
        assertThat(result.getBadgeStatus()).isEqualTo(SourceStatus.OK);
        assertThat(result.getAdHocStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(challenge(ChallengeSource.BADGE, STEPS_UUID)).isNotNull();
    }

    @Test
    void aProfileWithoutProfileIdFailsTheWeeklyReadInsteadOfFindingNobody() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(GarminSamples.PROFILE, 200, "{\"id\": 1}");
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(26632));

        SyncRun result = synchronise();

        assertThat(result.getAdHocStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo("BAD_RESPONSE");
        assertThat(GARMIN.requests(ACTIVE_AD_HOC)).isEmpty();
    }

    @Test
    void aWeeklyAnswerWithoutAChallengeListKeepsTheStoredChallenge() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(26632));
        synchronise();
        at(2026, 12, 14, 6, 40);
        GARMIN.respond(ACTIVE_AD_HOC, 200, "{}");

        SyncRun result = synchronise();

        assertThat(result.getAdHocStatus()).isEqualTo(SourceStatus.FAILED);
        assertThat(result.getErrorCode()).isEqualTo("BAD_RESPONSE");
        assertThat(challenge(ChallengeSource.AD_HOC, WEEKLY_ID).getState()).isEqualTo(ChallengeState.ACTIVE);
    }

    @Test
    void aWeeklyChallengeThatEndedIsClosedWithoutLookingInTheEndedList() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weekly(41000));
        synchronise();
        at(2026, 12, 14, 6, 40);
        GARMIN.respond(ACTIVE_AD_HOC, 200, "{\"challengeDTOs\": []}");

        synchronise();

        Challenge weekly = challenge(ChallengeSource.AD_HOC, WEEKLY_ID);
        assertThat(weekly.getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(weekly.getFinalSource()).isEqualTo(FinalSource.LAST_SNAPSHOT);
        assertThat(GARMIN.requests(COMPLETED)).isEmpty();
    }

    @Test
    void anEndedWeekKeepsThePlaceOfItsLastRead() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(27000));
        synchronise();
        at(2026, 12, 14, 6, 40);
        GARMIN.respond(ACTIVE_AD_HOC, 200, "{\"challengeDTOs\": []}");

        synchronise();

        ChallengeView ended = weeklyView();
        assertThat(ended.phase()).isEqualTo(ChallengePhase.ENDED);
        assertThat(ended.pace().status()).isEqualTo(PaceStatus.MISSED);
        assertThat(ended.standing().rank()).isEqualTo(4);
        assertThat(ended.standing().gap()).isEqualByComparingTo("1000");
    }

    @Test
    void theWeeksResultIsReadFromTheEndedChallengesAndBecomesFinalTheNextDayAfterNoon() {
        endedWeekAfterAReadBelowThePodium();
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(29000));
        synchronise();

        ChallengeView morning = weeklyView();
        assertThat(morning.phase()).isEqualTo(ChallengePhase.ENDED);
        assertThat(morning.standing().rank()).isEqualTo(3);
        assertThat(morning.standing().finalAt()).isNull();

        at(2026, 12, 14, 12, 45);
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(31500));
        SyncRun result = synchronise();

        assertThat(result.getStatus()).isEqualTo(SyncStatus.OK);
        ChallengeView settled = weeklyView();
        assertThat(settled.standing().rank()).isEqualTo(2);
        assertThat(settled.standing().finalAt()).isEqualTo(CLOCK.instant());
        assertThat(settled.pace().status()).isEqualTo(PaceStatus.DONE);
        assertThat(settled.progress()).isEqualByComparingTo("31500");
        assertThat(settled.finalSource()).isEqualTo(FinalSource.COMPLETED);
        assertThat(latest(challenge(ChallengeSource.AD_HOC, WEEKLY_ID)).getProgressDate())
            .isEqualTo(LocalDate.of(2026, 12, 13));

        at(2026, 12, 14, 14, 0);
        int asked = GARMIN.requests(PREVIOUS_AD_HOC).size();
        synchronise();

        assertThat(GARMIN.requests(PREVIOUS_AD_HOC)).hasSize(asked);
        assertThat(weeklyView().standing().finalAt()).isEqualTo(settled.standing().finalAt());
    }

    @Test
    void aWeekClosedWithoutItsResultStaysClosedWhileItIsReadBeforeNoon() {
        endedWeekAfterAReadBelowThePodium();
        GARMIN.respond(PREVIOUS_AD_HOC, 500, "{}");
        synchronise();
        Challenge closed = challenge(ChallengeSource.AD_HOC, WEEKLY_ID);

        at(2026, 12, 14, 7, 0);
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(29000));
        synchronise();

        Challenge read = challenge(ChallengeSource.AD_HOC, WEEKLY_ID);
        assertThat(read.getState()).isEqualTo(ChallengeState.ENDED);
        assertThat(read.getClosedAt()).isEqualTo(closed.getClosedAt());
        assertThat(read.getFinalSource()).isEqualTo(FinalSource.LAST_SNAPSHOT);
        assertThat(weeklyView().standing().rank()).isEqualTo(3);
    }

    @Test
    void aWeekStillListedAfterNoonIsFinalAtOnceAndNotReadAgain() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(27000));
        synchronise();
        at(2026, 12, 14, 12, 45);
        synchronise();

        at(2026, 12, 14, 14, 0);
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(99000));
        synchronise();

        ChallengeView settled = weeklyView();
        assertThat(settled.standing().finalAt()).isNotNull();
        assertThat(settled.standing().rank()).isEqualTo(4);
        assertThat(settled.progress()).isEqualByComparingTo("27000");
        assertThat(GARMIN.requests(PREVIOUS_AD_HOC)).isEmpty();
    }

    @Test
    void anEndedChallengeWithoutTheOwnersStepsIsNoResult() {
        endedWeekAfterAReadBelowThePodium();
        at(2026, 12, 14, 12, 45);
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(31500).replace("\"totalSteps\"", "\"steps\""));

        SyncRun result = synchronise();

        assertThat(result.getAdHocStatus()).isEqualTo(SourceStatus.OK);
        ChallengeView ended = weeklyView();
        assertThat(ended.standing().finalAt()).isNull();
        assertThat(ended.standing().rank()).isEqualTo(4);
        assertThat(ended.progress()).isEqualByComparingTo("27000");
    }

    @Test
    void theFinalResultStaysInSightOnceTheWeekEarnedStepsPodium() {
        endedWeekAfterAReadBelowThePodium();
        at(2026, 12, 14, 12, 45);
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), podium("2026-12-14T12:00:00.0")));
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(31500));
        synchronise();

        long weekly = challenge(ChallengeSource.AD_HOC, WEEKLY_ID).getId();
        assertThat(queries.month(java.time.YearMonth.of(2026, 12)).block()).extracting(ChallengeView::id).contains(weekly);
        assertThat(queries.endedWeeks().block()).extracting(ChallengeView::id).containsExactly(weekly);
    }

    @Test
    void aResultFinalisedOnTheThirdDayIsStillReportedTheNextMorning() {
        endedWeekAfterAReadBelowThePodium();
        at(2026, 12, 16, 12, 45);
        GARMIN.respond(PREVIOUS_AD_HOC, 200, weeklyRace(31500));
        synchronise();
        at(2026, 12, 17, 7, 0);

        assertThat(queries.endedWeeks().block()).extracting(ChallengeView::id)
            .containsExactly(challenge(ChallengeSource.AD_HOC, WEEKLY_ID).getId());
        at(2026, 12, 18, 7, 0);
        assertThat(queries.endedWeeks().block()).isEmpty();
    }

    /** The week of 7-13 December, read on the 10th; on the 14th in the morning Garmin lists it no more. */
    private void endedWeekAfterAReadBelowThePodium() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(ACTIVE_AD_HOC, 200, weeklyRace(27000));
        synchronise();
        at(2026, 12, 14, 6, 40);
        GARMIN.respond(ACTIVE_AD_HOC, 200, "{\"challengeDTOs\": []}");
    }

    private SyncRun synchronise() {
        return sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    private void awaitIdle() {
        long deadline = System.currentTimeMillis() + 3000;
        while (sync.isRunning()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("A synchronisation stays marked as running");
            }
            Thread.onSpinWait();
        }
    }

    private void waitUntilRunning() {
        long deadline = System.currentTimeMillis() + 5000;
        while (!sync.isRunning() || GARMIN.requests(NON_COMPLETED).isEmpty()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("The synchronisation did not start");
            }
            Thread.onSpinWait();
        }
    }

    private static void at(int year, int month, int day, int hour, int minute) {
        CLOCK.set(LocalDateTime.of(year, month, day, hour, minute));
    }

    private Challenge challenge(ChallengeSource source, String uuid) {
        return challenges.findBySourceAndGarminUuid(source, uuid).block();
    }

    private ChallengeSnapshot latest(Challenge challenge) {
        return snapshots.findByChallengeIdOrderBySyncedAt(challenge.getId()).last().block();
    }

    private DayChanges.Entry entry(DayChanges day, String uuid) {
        Challenge challenge = challenge(ChallengeSource.BADGE, uuid);
        return day.challenges().stream().filter(e -> e.challenge().id() == challenge.getId()).findFirst()
            .orElseThrow(() -> new AssertionError("No entry for " + uuid + " on " + day.date()));
    }
}
