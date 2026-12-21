package cloud.cholewa.sweatdeadline.challenge;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.LAST_USED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.lastUsed;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(OutputCaptureExtension.class)
class SyncRefreshIT extends IntegrationTest {

    private static final Instant UPLOAD = Instant.parse("2026-12-10T05:14:00Z");
    private static final Instant LATER_UPLOAD = Instant.parse("2026-12-10T06:00:00Z");

    @Autowired
    private SyncRefresh refresh;
    @Autowired
    private SyncService sync;
    @Autowired
    private ChallengeQueryService queries;
    @Autowired
    private ChallengeSnapshotRepository snapshots;
    @Autowired
    private SyncRunRepository runs;

    @BeforeEach
    void garmin() {
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(
            GarminSamples.jwt(Instant.parse("2026-12-11T05:00:00Z"), "access"), "cmVmcmVzaA=="));
        GARMIN.respond(VIRTUAL, 200, list());
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null)));
        GARMIN.respond(LAST_USED, 200, lastUsed(UPLOAD));
    }

    @Test
    void synchronisesOnlyWhenTheWatchHasUploadedSinceTheLastOne() {
        SyncRun first = tick();

        assertThat(first.getTrigger()).isEqualTo(SyncTrigger.AUTOMATIC);
        assertThat(first.getWatchUploadedAt()).isEqualTo(UPLOAD);
        assertThat(first.getChanged()).isEqualTo(1);
        at(6, 45);
        assertThat(tick()).isNull();
        assertThat(GARMIN.requests(NON_COMPLETED)).hasSize(1);

        at(6, 50);
        GARMIN.respond(LAST_USED, 200, lastUsed(LATER_UPLOAD));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("80000.0", null)));
        SyncRun second = tick();

        assertThat(second.getWatchUploadedAt()).isEqualTo(LATER_UPLOAD);
        assertThat(second.getChanged()).isEqualTo(1);
        SyncState state = queries.syncState().block();
        assertThat(state.watchUploadedAt()).isEqualTo(LATER_UPLOAD);
        assertThat(state.backoffUntil()).isNull();
    }

    @Test
    void synchronisesOnceAnHourEvenWithoutANewUpload() {
        tick();

        at(7, 35);
        assertThat(tick()).isNull();
        at(7, 40);
        SyncRun safety = tick();

        assertThat(safety.getChanged()).isZero();
        assertThat(GARMIN.requests(NON_COMPLETED)).hasSize(2);
    }

    @Test
    void keepsTheFirstAndTheLatestOfEqualReadingsOfADay() {
        tick();
        for (int hour = 8; hour <= 11; hour++) {
            at(hour, 0);
            tick();
        }

        List<ChallengeSnapshot> stored = snapshots.findAll().collectList().block();

        assertThat(stored).extracting(ChallengeSnapshot::getSyncedAt)
            .containsExactlyInAnyOrder(local(6, 40), local(11, 0));
        assertThat(queries.history(stored.getFirst().getChallengeId()).block().days())
            .singleElement()
            .satisfies(day -> assertThat(day.quality()).isEqualTo(DeltaQuality.IN_PROGRESS))
            .satisfies(day -> assertThat(day.delta()).isZero());
    }

    @Test
    void theEveningReadingStillClosesTheDay() {
        tick();
        at(12, 0);
        tick();
        CLOCK.set(LocalDateTime.of(2026, 12, 10, 23, 45));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 6, 0));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("76000.0", null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();

        DayChanges day = queries.day(LocalDate.of(2026, 12, 11)).block();

        assertThat(day.challenges()).singleElement()
            .satisfies(entry -> assertThat(entry.progress().delta()).isEqualByComparingTo("1000"));
        assertThat(snapshots.findAll().filter(ChallengeSnapshot::isClosesDay).collectList().block()).hasSize(1);
    }

    @Test
    void pausesForLongerWhileGarminAnswers429() {
        GARMIN.respond(LAST_USED, 429, "{}");
        assertThat(tick()).isNull();
        assertThat(queries.syncState().block().backoffUntil()).isEqualTo(local(6, 55));

        at(6, 45);
        assertThat(tick()).isNull();
        assertThat(GARMIN.requests(LAST_USED)).hasSize(1);
        assertThat(GARMIN.requests(NON_COMPLETED)).isEmpty();

        at(6, 55);
        assertThat(tick()).isNull();
        assertThat(queries.syncState().block().backoffUntil()).isEqualTo(local(7, 25));

        at(7, 30);
        GARMIN.respond(LAST_USED, 200, lastUsed(UPLOAD));
        assertThat(tick()).isNotNull();
        assertThat(queries.syncState().block().backoffUntil()).isNull();
    }

    @Test
    void doesNotRepeatAFailedReadEveryTick() {
        GARMIN.respond(LAST_USED, 200, lastUsed(local(6, 30)));
        GARMIN.respond(NON_COMPLETED, 500, "{}");

        assertThat(tick()).isNotNull();
        at(6, 45);
        assertThat(tick()).isNull();

        assertThat(GARMIN.requests(NON_COMPLETED)).hasSize(1);
        assertThat(queries.syncState().block().backoffUntil()).isEqualTo(local(6, 55));
    }

    @Test
    void pausesTheSynchronisationsWhenARunIsRefused() {
        GARMIN.respond(NON_COMPLETED, 403, "{}");
        tick();

        at(6, 45);
        assertThat(tick()).isNull();

        assertThat(runs.count().block()).isEqualTo(1);
        assertThat(queries.syncState().block().backoffUntil()).isEqualTo(local(6, 55));
    }

    @Test
    void keepsTheHourlyRunWhenTheWatchCheckDoesNotWork(CapturedOutput output) {
        GARMIN.respond(LAST_USED, 200, "{\"userDeviceId\": 1}");

        SyncRun run = tick();

        assertThat(run.getStatus()).isEqualTo(SyncStatus.OK);
        assertThat(run.getWatchUploadedAt()).isNull();
        assertThat(output.getOut()).contains("lastUsedDeviceUploadTime is missing among [userDeviceId]");
        at(7, 45);
        assertThat(tick()).isNotNull();
    }

    @Test
    void warnsAboutTheWatchCheckAfterTwoFailedChecksAndForgetsItAfterOneGoodCheck() {
        tick();
        Instant lastKnown = CLOCK.instant();
        at(7, 50);
        GARMIN.respond(LAST_USED, 500, "{}");
        tick();
        assertThat(queries.syncState().block().problems()).isEmpty();

        at(7, 55);
        tick();
        assertThat(GARMIN.requests(LAST_USED)).hasSize(2);
        assertThat(queries.syncState().block().problems()).isEmpty();

        at(8, 5);
        tick();
        assertThat(queries.syncState().block().problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.WATCH);
            assertThat(problem.problem()).isEqualTo(GarminProblem.REFUSED);
            assertThat(problem.code()).isEqualTo("UNAVAILABLE");
            assertThat(problem.lastGoodRead()).isEqualTo(lastKnown);
        });

        at(8, 35);
        GARMIN.respond(LAST_USED, 200, lastUsed(UPLOAD));
        tick();
        assertThat(queries.syncState().block().problems()).isEmpty();
    }

    @Test
    void aRateLimitedWatchCheckIsReportedWithTheEndOfThePause() {
        GARMIN.respond(LAST_USED, 429, "{}");
        tick();
        at(6, 55);
        tick();

        SyncState state = queries.syncState().block();
        assertThat(state.problems()).singleElement().satisfies(problem -> {
            assertThat(problem.source()).isEqualTo(GarminSource.WATCH);
            assertThat(problem.code()).isEqualTo("RATE_LIMITED");
        });
        assertThat(state.backoffUntil()).isEqualTo(local(7, 25));
        assertThat(state.syncBackoffUntil()).isEqualTo(local(7, 25));
    }

    @Test
    void aWatchCheckPauseAloneLeavesTheSynchronisationsRunning() {
        GARMIN.respond(LAST_USED, 500, "{}");
        tick();

        SyncState state = queries.syncState().block();
        assertThat(state.backoffUntil()).isEqualTo(local(6, 55));
        assertThat(state.syncBackoffUntil()).isNull();
    }

    private SyncRun tick() {
        return refresh.tick().block();
    }

    private static void at(int hour, int minute) {
        CLOCK.set(LocalDateTime.of(2026, 12, 10, hour, minute));
    }

    private static Instant local(int hour, int minute) {
        return LocalDateTime.of(2026, 12, 10, hour, minute).atZone(CLOCK.getZone()).toInstant();
    }
}
