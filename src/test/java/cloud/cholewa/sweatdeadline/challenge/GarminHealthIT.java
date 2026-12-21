package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.ACTIVE_AD_HOC;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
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

        assertThat(problems()).containsExactly(new SourceProblem(ChallengeSource.BADGE, GarminProblem.REFUSED,
            "FORBIDDEN", goodRead));
    }

    @Test
    void anAnswerGarminChangedIsReportedAsNeedingACodeFix() {
        GARMIN.respond(NON_COMPLETED, 200, "{\"not\": \"a list\"}");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(ChallengeSource.BADGE);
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
    void oneListFailingDoesNotBlameTheOthers() {
        GARMIN.respond(NON_COMPLETED, 200, list());
        GARMIN.respond(ACTIVE_AD_HOC, 500, "{}");

        synchronise();
        synchronise();

        assertThat(problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(ChallengeSource.AD_HOC);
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

    private void synchronise() {
        sync.synchronise(SyncTrigger.SCHEDULED).block();
    }

    private List<SourceProblem> problems() {
        return queries.syncState().block().problems();
    }
}
