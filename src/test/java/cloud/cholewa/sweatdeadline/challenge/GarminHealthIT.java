package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.ACTIVE_AD_HOC;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The Garmin health warning (docs/domain/challenges.md, "Garmin health"): a source is reported after two failed
 * attempts in a row, tells apart a login, a refusal and a changed answer, and is forgotten after one good read.
 */
class GarminHealthIT extends IntegrationTest {

    private static final String ACCESS = GarminSamples.jwt(Instant.parse("2026-12-11T05:00:00Z"), "access-1");

    @Autowired
    private SyncService sync;
    @Autowired
    private ChallengeQueryService queries;
    @Autowired
    private SyncRunRepository runs;
    @Autowired
    private WatchCheckHealth watchHealth;

    private int runCount;

    @BeforeEach
    void garminAnswers() {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(ACCESS, "cmVmcmVzaC0x"));
        GARMIN.respond(VIRTUAL, 200, list());
    }

    @Test
    void aSingleFailureIsNoWarning() {
        GARMIN.respond(NON_COMPLETED, 403, "{}");

        synchronise();

        assertThat(problems()).isEmpty();
    }

    @Test
    void aRefusalRepeatedTwiceIsReportedAsWaitingAndNamesTheLastGoodRead() {
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();
        Instant goodRead = CLOCK.instant();
        GARMIN.respond(NON_COMPLETED, 403, "{}");

        synchronise();
        synchronise();

        assertThat(problems()).containsExactly(new SourceProblem(GarminSource.BADGE, GarminProblem.REFUSED,
            "FORBIDDEN", goodRead));
    }

    @Test
    void anAnswerGarminChangedIsReportedAsNeedingACodeFix() {
        GARMIN.respond(NON_COMPLETED, 200, "{\"not\": \"a list\"}");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.BADGE);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
            assertThat(problem.code()).isEqualTo("BAD_RESPONSE");
            assertThat(problem.lastGoodRead()).isNull();
        });
    }

    @Test
    void aNeededLoginIsReportedAtOnceForTheWholeAccess() {
        GARMIN.respond(NON_COMPLETED, 401, "{}");

        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isNull();
            assertThat(problem.problem()).isEqualTo(GarminProblem.LOGIN);
        });
    }

    @Test
    void aWatchCheckFailingTwiceIsAProblemOfItsOwnWhileTheListsReadWell() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        synchronise();
        watchHealth.failed(GarminFailure.UNAVAILABLE);
        assertThat(problems()).isEmpty();
        watchHealth.failed(GarminFailure.UNAVAILABLE);

        assertThat(problems()).extracting(SourceProblem::source, SourceProblem::problem, SourceProblem::code)
            .containsExactly(tuple(GarminSource.WATCH, GarminProblem.REFUSED, "UNAVAILABLE"));

        watchHealth.succeeded();
        assertThat(problems()).isEmpty();
    }

    @Test
    void aFailingListHidesTheWatchCheckProblem() {
        GARMIN.respond(NON_COMPLETED, 403, "{}");
        synchronise();
        synchronise();
        watchHealth.failed(GarminFailure.UNAVAILABLE);
        watchHealth.failed(GarminFailure.UNAVAILABLE);

        assertThat(problems()).extracting(SourceProblem::source).containsExactly(GarminSource.BADGE);
    }

    @Test
    void aNeededLoginStaysTheOnlyWarningWhileTheWatchCheckFails() {
        GARMIN.respond(NON_COMPLETED, 401, "{}");
        synchronise();
        watchHealth.failed(GarminFailure.LOGIN_REQUIRED);
        watchHealth.failed(GarminFailure.LOGIN_REQUIRED);

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isNull();
            assertThat(problem.problem()).isEqualTo(GarminProblem.LOGIN);
        });
    }

    @Test
    void oneListFailingDoesNotBlameTheOthers() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(ACTIVE_AD_HOC, 500, "{}");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.AD_HOC);
            assertThat(problem.problem()).isEqualTo(GarminProblem.REFUSED);
        });
    }

    @Test
    void theWarningGoesAwayByItselfAfterOneGoodRead() {
        GARMIN.respond(NON_COMPLETED, 403, "{}");
        synchronise();
        synchronise();
        assertThat(problems()).hasSize(1);

        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        synchronise();

        assertThat(problems()).isEmpty();
    }

    @Test
    void aTokenRefreshThatFailsBeforeAnyListIsReadFailsEveryListInsteadOfSkippingThem() {
        GARMIN.respond(TOKEN, 500, "{}");

        synchronise();
        runCount += MINUTES_IN_THE_AVAILABLE_INTERVAL;
        synchronise();

        assertThat(problems()).extracting(SourceProblem::source, SourceProblem::problem)
            .containsExactly(tuple(GarminSource.BADGE, GarminProblem.REFUSED),
                tuple(GarminSource.VIRTUAL, GarminProblem.REFUSED),
                tuple(GarminSource.AD_HOC, GarminProblem.REFUSED),
                tuple(GarminSource.AVAILABLE, GarminProblem.REFUSED));
    }

    @Test
    void aTokenAnswerWithoutAnAccessTokenIsAChangedAnswer() {
        GARMIN.respond(TOKEN, 200, "{}");

        synchronise();
        synchronise();

        assertThat(problems()).isNotEmpty().allSatisfy(problem -> assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED));
    }

    @Test
    void aBadgeListThatCannotBeDecodedIsAChangedAnswer() {
        GARMIN.respond(NON_COMPLETED, 200, "[{\"badgeProgressValue\": [1]}]");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.BADGE);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
        });
    }

    @Test
    void aVirtualListThatCannotBeDecodedIsAChangedAnswer() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(VIRTUAL, 200, "[{\"badgeProgressValue\": [1]}]");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.VIRTUAL);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
        });
    }

    @Test
    void aWeeklyAnswerThatCannotBeDecodedIsAChangedAnswer() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(ACTIVE_AD_HOC, 200, "{\"challengeDTOs\": \"not a list\"}");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.AD_HOC);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
        });
    }

    @Test
    void anInternalErrorOfTheApplicationIsNeverReportedAsGarminsAndOldRunsKeepTheirRunCode() {
        runs.save(SyncRun.builder().trigger(SyncTrigger.SCHEDULED).startedAt(CLOCK.instant()).status(SyncStatus.FAILED)
            .errorCode("INTERNAL").build()).block();
        runs.save(SyncRun.builder().trigger(SyncTrigger.SCHEDULED).startedAt(CLOCK.instant().plusSeconds(1))
            .status(SyncStatus.FAILED).errorCode("INTERNAL").build()).block();
        assertThat(problems()).isEmpty();

        // a run from before migration V8: the list failed, only the run's own code is known
        runs.save(SyncRun.builder().trigger(SyncTrigger.SCHEDULED).startedAt(CLOCK.instant().plusSeconds(2))
            .status(SyncStatus.FAILED).badgeStatus(SourceStatus.FAILED).errorCode("BAD_RESPONSE").build()).block();
        runs.save(SyncRun.builder().trigger(SyncTrigger.SCHEDULED).startedAt(CLOCK.instant().plusSeconds(3))
            .status(SyncStatus.FAILED).badgeStatus(SourceStatus.FAILED).errorCode("BAD_RESPONSE").build()).block();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.BADGE);
            assertThat(problem.problem()).isEqualTo(GarminProblem.CHANGED);
        });
    }

    /** The list of challenges not joined is read at most this often, so the second failed attempt waits for it. */
    private static final int MINUTES_IN_THE_AVAILABLE_INTERVAL = 360;

    /** Every run starts a minute after the previous one: the test clock is frozen, and equal start times have no order. */
    private void synchronise() {
        CLOCK.set(START.plusMinutes(++runCount));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    private List<SourceProblem> problems() {
        return queries.syncState().block().problems();
    }
}
