package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.ChallengeKind;
import cloud.cholewa.sweatdeadline.challenge.ChallengePhase;
import cloud.cholewa.sweatdeadline.challenge.ChallengeSource;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import cloud.cholewa.sweatdeadline.challenge.ChallengeState;
import cloud.cholewa.sweatdeadline.challenge.ChallengeUnit;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.DayProgress;
import cloud.cholewa.sweatdeadline.challenge.DeltaQuality;
import cloud.cholewa.sweatdeadline.challenge.Forecast;
import cloud.cholewa.sweatdeadline.challenge.Pace;
import cloud.cholewa.sweatdeadline.challenge.PaceStatus;
import cloud.cholewa.sweatdeadline.challenge.Standing;
import cloud.cholewa.sweatdeadline.challenge.SyncRunView;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

/** An invented morning of 18 December 2026. */
final class SampleData {

    static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    static final Clock CLOCK = Clock.fixed(at(TODAY, 7, 0), WARSAW);

    private SampleData() {
    }

    static ReportProperties properties() {
        return new ReportProperties(false, "0 0 7 * * *", true, "0 0 23 * * *", "from@example.test",
            "to@example.test", "https://app.example.test", Duration.ofSeconds(5), Duration.ofMinutes(10),
            List.of(Duration.ofMinutes(10), Duration.ofMinutes(20)), Duration.ofMinutes(30), Duration.ofMinutes(15),
            Duration.ofMinutes(5), Duration.ofHours(9), Duration.ofHours(2));
    }

    static final ChallengeView STEPS = view(1, "Step Month", "challenge_total_step_300k_2026_12", 4,
        ChallengeUnit.STEPS, "300000", "188400", PaceStatus.ON_TRACK, "7971.43", "164516", 14);
    static final ChallengeView RUN = view(2, "Run 50 Miles", "challenge_total_run_50miles_2026_12", 1,
        ChallengeUnit.DISTANCE_M, "80467.2", "31200", PaceStatus.BEHIND, "3519.09", "44127", 14);
    static final ChallengeView CALORIES = view(3, "Calories", "challenge_total_8000_calories_2026_12", 9,
        ChallengeUnit.ACTIVE_CALORIES, "8000", "3900", PaceStatus.BEHIND, "292.86", "4387", 14);
    private static final ChallengeView ACTIVE_MONTH = view(4, "Active Month", "challenge_total_activity_20_2026_12", 1,
        ChallengeUnit.ACTIVITIES, "20", "19", PaceStatus.BEHIND, "1", "19.5", 1);
    private static final ChallengeView WALK = view(5, "Walk 15 Hours", "challenge_total_walk_15_hours_2026_12", 5,
        ChallengeUnit.SECONDS, "54000", "36600", PaceStatus.ON_TRACK, "1243", "29600", 14);
    static final ChallengeView CARDIO = view(6, "Cardio", "challenge_cardio_3_hours_2026_12", 11,
        ChallengeUnit.SECONDS, "10800", "10800", PaceStatus.DONE, "0", "5900", 14);
    private static final ChallengeView K2 = view(7, "K2", "virtual_climb_k2", 13,
        ChallengeUnit.ELEVATION_M, "8611", "1204", PaceStatus.NOT_APPLICABLE, "0", "0", 14);
    private static final ChallengeView NEXT = upcoming(view(8, "Holiday Run", "challenge_holiday_run_2026_12", 1,
        ChallengeUnit.DISTANCE_M, "5000", "0", PaceStatus.UPCOMING, "0", "0", 14));

    /** The weekly step challenge, fifth with 24 996 steps and 3 412 short of the third place. */
    static ChallengeView weekly(Standing standing) {
        return new ChallengeView(9, ChallengeSource.AD_HOC, "Weekly 50K steps", "adhoc_steps_50k",
            ChallengeKind.CUMULATIVE, 4, ChallengeUnit.STEPS, 5, null, TODAY.minusDays(4), TODAY.plusDays(2),
            ChallengeState.ACTIVE, ChallengePhase.RUNNING, new BigDecimal("24996"), at(TODAY, 6, 40), null, false, null,
            null, null, new Pace(PaceStatus.BEHIND, 3L, null, null, null, null, null), standing, null);
    }

    /** The week that ended yesterday. */
    static ChallengeView endedWeek(Standing standing) {
        return new ChallengeView(10, ChallengeSource.AD_HOC, "Weekly 40K steps", "adhoc_steps_40k",
            ChallengeKind.CUMULATIVE, 4, ChallengeUnit.STEPS, 5, null, TODAY.minusDays(7), TODAY.minusDays(1),
            ChallengeState.ENDED, ChallengePhase.ENDED, new BigDecimal("24996"), at(TODAY, 6, 40), null, false, null,
            null, null, new Pace(PaceStatus.MISSED, 0L, null, null, null, null, null), standing, null);
    }

    /** A challenge that has been running for 17 days and one that starts in 14: what the owner has not joined. */
    static List<AvailableView> available() {
        return List.of(
            new AvailableView(1, "Run 300 km", "challenge_total_run_300km_2026_12", 1, ChallengeUnit.DISTANCE_M, 1,
                new BigDecimal("300000"), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), ChallengePhase.RUNNING,
                null, 17L, 14L, new BigDecimal("21428.571"), new BigDecimal("9677.419"), null, null),
            new AvailableView(2, "Step Month", "challenge_total_step_300k_2027_01", 4, ChallengeUnit.STEPS, 5,
                new BigDecimal("300000"), LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), ChallengePhase.UPCOMING,
                14L, null, 31L, new BigDecimal("9677.419"), new BigDecimal("9677.419"), null, null));
    }

    static List<ChallengeView> current() {
        return List.of(RUN, CALORIES, ACTIVE_MONTH, STEPS, WALK, CARDIO, K2, NEXT);
    }

    static DayChanges yesterday() {
        DayChanges.Entry meditations = entry(simple("challenge_meditations_2026_12", ChallengeUnit.DAYS),
            DeltaQuality.NO_DATA, null);
        return new DayChanges(TODAY.minusDays(1),
            List.of(
                entry(STEPS, DeltaQuality.COMPLETE, "11240"),
                entry(RUN, DeltaQuality.COMPLETE, "8200"),
                entry(CALORIES, DeltaQuality.NOT_CLOSED, "310"),
                entry(WALK, DeltaQuality.SPANS_DAYS, "4200"),
                entry(ACTIVE_MONTH, DeltaQuality.COMPLETE, "0"),
                entry(K2, DeltaQuality.BASELINE, null),
                entry(simple("challenge_total_25_likes_2026_12", ChallengeUnit.LIKES), DeltaQuality.NOT_CLOSED, "0"),
                meditations),
            List.of(simple("challenge_walk_3mi_2026_12", ChallengeUnit.DISTANCE_M)),
            List.of(CARDIO),
            List.of(simple("challenge_walking_average_pace_2026_12", ChallengeUnit.DISTANCE_M)),
            List.of());
    }

    /** An invented evening of the same day. */
    static DayChanges today() {
        return new DayChanges(TODAY,
            List.of(
                todayEntry(STEPS, "9120", false),
                todayEntry(RUN, "5100", false),
                todayEntry(WALK, "3600", true),
                todayEntry(CALORIES, "0", false),
                todayEntry(ACTIVE_MONTH, "0", false),
                entry(simple("challenge_meditations_2026_12", ChallengeUnit.DAYS), DeltaQuality.NO_DATA, null)),
            List.of(), List.of(CARDIO), List.of(ACTIVE_MONTH), List.of());
    }

    private static DayChanges.Entry todayEntry(ChallengeView view, String delta, boolean earlierDays) {
        return new DayChanges.Entry(view, new DayProgress(TODAY, view.progress(), new BigDecimal(delta),
            DeltaQuality.IN_PROGRESS, TODAY.minusDays(1), at(TODAY.minusDays(1), 23, 45), at(TODAY, 23, 0), false,
            earlierDays, false));
    }

    /** A challenge first imported this morning: there is no earlier day to count from. */
    static DayChanges.Entry sinceFirstReading(ChallengeView view, String delta) {
        return new DayChanges.Entry(view, new DayProgress(TODAY, view.progress(), new BigDecimal(delta),
            DeltaQuality.IN_PROGRESS, TODAY, at(TODAY, 6, 40), at(TODAY, 23, 0), false, false, false));
    }

    static SyncState readAt(int hour, int minute) {
        SyncRunView run = run(at(TODAY, hour, minute), SyncStatus.OK);
        return new SyncState(null, false, false, run, run, false, List.of(), null, null, null);
    }

    static DayChanges day(DayChanges.Entry... entries) {
        return new DayChanges(TODAY.minusDays(1), Arrays.asList(entries), List.of(), List.of(), List.of(), List.of());
    }

    static DayChanges.Entry entry(ChallengeView view, DeltaQuality quality, String delta) {
        boolean full = quality == DeltaQuality.COMPLETE;
        return new DayChanges.Entry(view, new DayProgress(TODAY.minusDays(1), view.progress(),
            delta == null ? null : new BigDecimal(delta), quality, TODAY.minusDays(2), at(TODAY.minusDays(3), 23, 45),
            at(TODAY.minusDays(1), 23, 45), full, quality == DeltaQuality.SPANS_DAYS, full));
    }

    static ChallengeView unknown(String name) {
        return view(20, name, null, 99, ChallengeUnit.COUNT, "10", "1", PaceStatus.NOT_APPLICABLE, "0", "0", 14);
    }

    private static ChallengeView simple(String key, ChallengeUnit unit) {
        return view(10, key, key, 4, unit, "100", "10", PaceStatus.BEHIND, "1", "50", 14);
    }

    static SyncState fresh() {
        return read(SyncStatus.OK);
    }

    static SyncState read(SyncStatus status) {
        SyncRunView run = run(at(TODAY, 6, 40), status);
        return new SyncState(null, false, false, run, run, false, List.of(), null, null, null);
    }

    static SyncState staleAndLoggedOut() {
        SyncRunView success = run(at(TODAY.minusDays(2), 23, 45), SyncStatus.OK);
        return new SyncState(null, true, false, run(at(TODAY, 6, 40), SyncStatus.FAILED), success, false,
            List.of(new SourceProblem(null, GarminProblem.LOGIN, null, success.startedAt())), null, null, null);
    }

    static SyncState neverRead() {
        return new SyncState(null, false, false, null, null, true, List.of(), null, null, null);
    }

    private static SyncRunView run(Instant startedAt, SyncStatus status) {
        return new SyncRunView(1, SyncTrigger.SCHEDULED, startedAt, startedAt, status, null, null, null, null, null, null, null,
            null, null, null, null);
    }

    private static ChallengeView upcoming(ChallengeView view) {
        return new ChallengeView(view.id(), view.source(), view.name(), view.badgeKey(), view.kind(), view.categoryId(),
            view.unit(), view.unitId(), view.goal(), view.startDate(), view.endDate(), view.state(),
            ChallengePhase.UPCOMING, view.progress(), view.progressAt(), view.percent(), view.earned(), view.earnedAt(),
            view.joinedSeenAt(), view.finalSource(), view.pace(), view.standing(), view.forecast());
    }

    /** The same challenge, earned at that time. */
    static ChallengeView earnedAt(ChallengeView view, LocalDateTime earnedAt) {
        return new ChallengeView(view.id(), view.source(), view.name(), view.badgeKey(), view.kind(), view.categoryId(),
            view.unit(), view.unitId(), view.goal(), view.startDate(), view.endDate(), view.state(), view.phase(),
            view.progress(), view.progressAt(), view.percent(), true, earnedAt, view.joinedSeenAt(),
            view.finalSource(), view.pace(), view.standing(), view.forecast());
    }

    /** The same challenge with a finish forecast. */
    static ChallengeView withForecast(ChallengeView view, Forecast forecast) {
        return new ChallengeView(view.id(), view.source(), view.name(), view.badgeKey(), view.kind(), view.categoryId(),
            view.unit(), view.unitId(), view.goal(), view.startDate(), view.endDate(), view.state(), view.phase(),
            view.progress(), view.progressAt(), view.percent(), view.earned(), view.earnedAt(), view.joinedSeenAt(),
            view.finalSource(), view.pace(), view.standing(), forecast);
    }

    private static ChallengeView view(long id, String name, String key, int category, ChallengeUnit unit, String goal,
                                      String progress, PaceStatus status, String perDay, String expected, long daysLeft) {
        BigDecimal target = new BigDecimal(goal);
        BigDecimal value = new BigDecimal(progress);
        Pace pace = new Pace(status, daysLeft, target.subtract(value).max(BigDecimal.ZERO), new BigDecimal(perDay),
            BigDecimal.ONE, new BigDecimal(expected), BigDecimal.ONE);
        return new ChallengeView(id, ChallengeSource.BADGE, name, key, ChallengeKind.CUMULATIVE, category, unit, 0,
            target, LocalDate.of(2026, 12, 1), TODAY.plusDays(daysLeft - 1), ChallengeState.ACTIVE,
            ChallengePhase.RUNNING, value, at(TODAY, 6, 40),
            value.multiply(BigDecimal.valueOf(100)).divide(target, 1, RoundingMode.HALF_UP),
            status == PaceStatus.DONE, status == PaceStatus.DONE ? LocalDateTime.of(2026, 12, 17, 18, 0) : null,
            null, null, pace, null, null);
    }

    static Instant at(LocalDate date, int hour, int minute) {
        return date.atTime(hour, minute).atZone(WARSAW).toInstant();
    }
}
