package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminConnection;
import cloud.cholewa.sweatdeadline.garmin.GarminTokenService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple4;

/**
 * Read side for the UI and the e-mail report: current challenges, one day's changes, one challenge's history and
 * the synchronisation state. Days are in {@code sweat-deadline.zone}.
 */
@Service
@RequiredArgsConstructor
public class ChallengeQueryService {

    private static final Comparator<ChallengeView> RISK_ORDER = Comparator
        .comparing(ChallengeQueryService::notRunning)
        .thenComparing(ChallengeQueryService::paceRatio, Comparator.reverseOrder())
        .thenComparing(ChallengeView::endDate, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(ChallengeView::name);
    private static final Comparator<ChallengeView> MONTH_ORDER = Comparator
        .comparing(ChallengeView::startDate, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(ChallengeView::name);
    private static final Comparator<DayChanges.Entry> BY_NAME = Comparator.comparing(ChallengeQueryService::name);

    /** The monthly challenge that, once earned, hides the weekly step challenge (the owner's decision). */
    private static final String STEPS_PODIUM = "steps podium";

    private final ChallengeRepository challenges;
    private final ChallengeSnapshotRepository snapshots;
    private final SyncRunRepository runs;
    private final SyncService sync;
    private final GarminTokenService tokens;
    private final SyncProperties properties;
    private final GarminBackoff backoff;
    private final GarminHealth health;
    private final Clock clock;

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** The challenges the application first saw earned after that moment, for the e-mails. */
    public Mono<List<EarnedChallenge>> earnedSince(Instant since) {
        return challenges.findByEarnedSeenAtGreaterThan(since)
            .map(ChallengeQueryService::earned)
            .collectList();
    }

    private static EarnedChallenge earned(Challenge challenge) {
        return new EarnedChallenge(challenge.getBadgeKey(), challenge.getName());
    }

    /**
     * Joined challenges that are upcoming or running, most at risk first: running ones by pace ratio, then the
     * others by end date. A challenge past its end date is left out even while it is still stored as active, until
     * the next synchronisation settles its final value.
     */
    public Mono<List<ChallengeView>> current() {
        LocalDate today = today();
        // every state is read: an earned Steps Podium hides the weekly challenge even once it left the joined list
        return challenges.findAll().collectList()
            .map(list -> withoutHiddenWeekly(list, today))
            .map(ChallengeQueryService::active)
            .flatMap(list -> views(list, today))
            .map(ChallengeQueryService::notEndedByRisk);
    }

    /** Weekly step weeks that ended within the last days, final or not; for the e-mail report. */
    public Mono<List<ChallengeView>> endedWeeks() {
        LocalDate today = today();
        return challenges.findAll().collectList()
            .map(list -> withoutHiddenWeekly(list, today))
            .map(list -> recentlyEndedWeeks(list, today))
            .flatMap(list -> views(list, today));
    }

    /**
     * Joined challenges whose dates overlap {@code month}, ended and left ones included; virtual challenges while
     * active or closed in that month.
     */
    public Mono<List<ChallengeView>> month(YearMonth month) {
        LocalDate today = today();
        LocalDate first = month.atDay(1);
        LocalDate last = month.atEndOfMonth();
        return challenges.findAll()
            .filter(c -> inMonth(c, first, last))
            .collectList()
            .map(list -> withoutHiddenWeekly(list, today))
            .flatMap(list -> views(list, today))
            .map(ChallengeQueryService::byStartDate);
    }

    public Mono<ChallengeView> one(long id) {
        LocalDate today = today();
        return challenges.findById(id).flatMap(c -> views(List.of(c), today)).map(List::getFirst);
    }

    public Mono<ChallengeHistory> history(long id) {
        LocalDate today = today();
        return challenges.findById(id).flatMap(challenge -> history(challenge, today));
    }

    /**
     * What changed on {@code date}; for the e-mail report usually yesterday.
     */
    public Mono<DayChanges> day(LocalDate date) {
        LocalDate today = today();
        return challenges.findAll().collectList()
            .map(all -> withoutHiddenWeekly(all, date))
            .flatMap(all -> day(all, date, today));
    }

    public Mono<SyncState> syncState() {
        Mono<SyncRunView> last = runs.findFirstByOrderByStartedAtDesc().map(SyncRunView::of);
        Mono<SyncRunView> lastSuccessful = lastBadgeRead().map(SyncRunView::of);
        Mono<Instant> uploaded = runs.findFirstByWatchUploadedAtNotNullOrderByStartedAtDesc()
            .map(SyncRun::getWatchUploadedAt);
        return Mono.zip(tokens.connection(), optional(last), optional(lastSuccessful), optional(uploaded))
            .flatMap(this::withProblems);
    }

    private Mono<SyncState> withProblems(Tuple4<GarminConnection, Optional<SyncRunView>, Optional<SyncRunView>,
        Optional<Instant>> read) {
        GarminConnection connection = read.getT1();
        Instant lastRead = read.getT3().map(SyncRunView::startedAt).orElse(null);
        return health.problems(connection.loginNeeded(), lastRead)
            .map(problems -> syncState(read, problems));
    }

    private SyncState syncState(Tuple4<GarminConnection, Optional<SyncRunView>, Optional<SyncRunView>,
        Optional<Instant>> read, List<SourceProblem> problems) {
        SyncRunView success = read.getT3().orElse(null);
        boolean stale = success == null || isStale(success.startedAt());
        return new SyncState(read.getT1(), read.getT1().loginNeeded(), sync.isRunning(), read.getT2().orElse(null),
            success, stale, problems, read.getT4().orElse(null), backoff.until().orElse(null),
            backoff.syncUntil().orElse(null));
    }

    /**
     * Whether the joined badge challenges were not read within {@code stale-after}. Freshness follows the badge
     * list only: a run that read just the virtual list does not make the data fresh.
     */
    public Mono<Boolean> stale() {
        return lastBadgeRead().map(SyncRun::getStartedAt).map(this::isStale).defaultIfEmpty(true);
    }

    private Mono<SyncRun> lastBadgeRead() {
        return runs.findFirstByBadgeStatusOrderByStartedAtDesc(SourceStatus.OK);
    }

    private boolean isStale(Instant readAt) {
        return readAt.plus(properties.staleAfter()).isBefore(clock.instant());
    }

    private Mono<List<ChallengeView>> views(List<Challenge> list, LocalDate today) {
        if (list.isEmpty()) {
            return Mono.just(List.of());
        }
        return snapshots.findUpTo(ids(list), today)
            .collectList()
            .map(ChallengeQueryService::byChallenge)
            .map(readings -> views(list, readings, today));
    }

    private static List<ChallengeView> views(List<Challenge> list, Map<Long, List<ChallengeSnapshot>> readings,
                                             LocalDate today) {
        return list.stream().map(c -> view(c, readings, today)).toList();
    }

    private static ChallengeView view(Challenge challenge, Map<Long, List<ChallengeSnapshot>> readings, LocalDate today) {
        return ChallengeView.of(challenge, readings.getOrDefault(challenge.getId(), List.of()), today);
    }

    private Mono<ChallengeHistory> history(Challenge challenge, LocalDate today) {
        return snapshots.findByChallengeIdOrderBySyncedAt(challenge.getId()).collectList()
            .map(list -> history(challenge, list, today));
    }

    private static ChallengeHistory history(Challenge challenge, List<ChallengeSnapshot> list, LocalDate today) {
        return new ChallengeHistory(ChallengeView.of(challenge, list, today),
            ProgressCalculator.history(challenge, list, today));
    }

    private Mono<DayChanges> day(List<Challenge> all, LocalDate date, LocalDate today) {
        List<Challenge> running = all.stream().filter(c -> runningOn(c, date)).toList();
        return Mono.zip(snapshotsUpTo(running, date), views(all, today), runsOn(date))
            .map(t -> day(all, running, t.getT1(), t.getT2(), t.getT3(), date, today));
    }

    private DayChanges day(List<Challenge> all, List<Challenge> running, Map<Long, List<ChallengeSnapshot>> upTo,
                           List<ChallengeView> views, List<SyncRunView> dayRuns, LocalDate date, LocalDate today) {
        Map<Long, ChallengeView> byId = views.stream().collect(Collectors.toMap(ChallengeView::id, Function.identity()));
        List<DayChanges.Entry> entries = running.stream()
            .map(c -> entry(c, byId, upTo, date, today))
            .sorted(BY_NAME)
            .toList();
        return new DayChanges(date, entries,
            pick(all, byId, c -> joinedOn(c, date)),
            pick(all, byId, c -> earnedOn(c, date)),
            pick(all, byId, c -> endsOn(c, date)),
            dayRuns);
    }

    private static DayChanges.Entry entry(Challenge challenge, Map<Long, ChallengeView> byId,
                                          Map<Long, List<ChallengeSnapshot>> upTo, LocalDate date, LocalDate today) {
        List<ChallengeSnapshot> readings = upTo.getOrDefault(challenge.getId(), List.of());
        return new DayChanges.Entry(byId.get(challenge.getId()), ProgressCalculator.day(challenge, readings, date, today));
    }

    private Mono<Map<Long, List<ChallengeSnapshot>>> snapshotsUpTo(List<Challenge> running, LocalDate date) {
        if (running.isEmpty()) {
            return Mono.just(Map.of());
        }
        return snapshots.findUpTo(ids(running), date).collectList().map(ChallengeQueryService::byChallenge);
    }

    private Mono<List<SyncRunView>> runsOn(LocalDate date) {
        ZonedDateTime from = date.atStartOfDay(clock.getZone());
        return runs
            .findByStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAt(from.toInstant(), from.plusDays(1).toInstant())
            .map(SyncRunView::of)
            .collectList();
    }

    private boolean joinedOn(Challenge c, LocalDate date) {
        return c.getJoinedSeenAt() != null && LocalDate.ofInstant(c.getJoinedSeenAt(), clock.getZone()).equals(date);
    }

    private static boolean earnedOn(Challenge c, LocalDate date) {
        return c.getEarnedAt() != null && c.getEarnedAt().toLocalDate().equals(date);
    }

    private static boolean endsOn(Challenge c, LocalDate date) {
        return date.equals(c.getEndDate()) && c.getState() != ChallengeState.LEFT;
    }

    private boolean inMonth(Challenge c, LocalDate first, LocalDate last) {
        if (c.getStartDate() == null || c.getEndDate() == null) {
            return virtualInMonth(c, first, last);
        }
        return !c.getStartDate().isAfter(last) && !c.getEndDate().isBefore(first);
    }

    private static List<Challenge> active(List<Challenge> list) {
        return list.stream().filter(c -> c.getState() == ChallengeState.ACTIVE).toList();
    }

    private List<Challenge> recentlyEndedWeeks(List<Challenge> list, LocalDate today) {
        return list.stream().filter(c -> recentlyEndedWeek(c, today)).toList();
    }

    /** Still awaited, or finalised yesterday or today, whenever it ended: the e-mail after the final result lists it. */
    private boolean recentlyEndedWeek(Challenge c, LocalDate today) {
        return c.getSource() == ChallengeSource.AD_HOC && c.getState() != ChallengeState.LEFT
            && (WeeklyResult.recentlyEnded(c.getEndDate(), today) || finalisedSince(c, today.minusDays(1)));
    }

    private boolean finalisedSince(Challenge c, LocalDate day) {
        return c.getRankingFinalAt() != null && !LocalDate.ofInstant(c.getRankingFinalAt(), clock.getZone()).isBefore(day);
    }

    private static List<ChallengeView> notEndedByRisk(List<ChallengeView> views) {
        return views.stream().filter(ChallengeQueryService::notEnded).sorted(RISK_ORDER).toList();
    }

    private static List<ChallengeView> byStartDate(List<ChallengeView> views) {
        return views.stream().sorted(MONTH_ORDER).toList();
    }

    private static boolean notEnded(ChallengeView view) {
        return view.phase() != ChallengePhase.ENDED;
    }

    private static boolean notRunning(ChallengeView view) {
        return view.phase() != ChallengePhase.RUNNING;
    }

    /** Pace ratio for ordering; -1 (least at risk) when there is none. */
    private static BigDecimal paceRatio(ChallengeView view) {
        if (view.pace() == null || view.pace().paceRatio() == null) {
            return BigDecimal.valueOf(-1);
        }
        return view.pace().paceRatio();
    }

    private static String name(DayChanges.Entry entry) {
        return entry.challenge().name();
    }

    private static List<Long> ids(List<Challenge> list) {
        return list.stream().map(Challenge::getId).toList();
    }

    private static Map<Long, List<ChallengeSnapshot>> byChallenge(List<ChallengeSnapshot> list) {
        return list.stream().collect(Collectors.groupingBy(ChallengeSnapshot::getChallengeId));
    }

    /**
     * The weekly ad-hoc step challenge is left out while the Steps Podium challenge, running on {@code day}, has
     * been earned by then: the owner wants it only until the monthly step goal is met. The final result of a week
     * that had ended by the day the badge was earned stays: it is what the badge was earned with, or before.
     */
    private List<Challenge> withoutHiddenWeekly(List<Challenge> list, LocalDate day) {
        Optional<LocalDate> earned = list.stream()
            .filter(c -> podiumEarnedBy(c, day))
            .map(ChallengeQueryService::earnedDay)
            .min(Comparator.naturalOrder());
        return earned.map(date -> withoutWeeklyAfter(list, date)).orElse(list);
    }

    private static LocalDate earnedDay(Challenge c) {
        return c.getEarnedAt().toLocalDate();
    }

    private static List<Challenge> withoutWeeklyAfter(List<Challenge> list, LocalDate earned) {
        return list.stream().filter(c -> shownDespitePodium(c, earned)).toList();
    }

    private static boolean shownDespitePodium(Challenge c, LocalDate earned) {
        return c.getSource() != ChallengeSource.AD_HOC
            || c.getRankingFinalAt() != null && c.getEndDate() != null && !c.getEndDate().isAfter(earned);
    }

    private boolean podiumEarnedBy(Challenge c, LocalDate day) {
        boolean podium = c.getName() != null && c.getName().toLowerCase(Locale.ROOT).contains(STEPS_PODIUM);
        return podium && c.getEarnedAt() != null && !c.getEarnedAt().toLocalDate().isAfter(day) && runningOn(c, day);
    }

    private boolean runningOn(Challenge c, LocalDate date) {
        if (LocalDate.ofInstant(c.getFirstSeenAt(), clock.getZone()).isAfter(date)) {
            return false;
        }
        if (c.getStartDate() != null && date.isBefore(c.getStartDate())) {
            return false;
        }
        if (c.getEndDate() != null) {
            return !date.isAfter(c.getEndDate()) && (c.getState() != ChallengeState.LEFT || !closedBefore(c, date));
        }
        return !closedBefore(c, date);
    }

    private boolean closedBefore(Challenge c, LocalDate date) {
        return c.getClosedAt() != null && LocalDate.ofInstant(c.getClosedAt(), clock.getZone()).isBefore(date);
    }

    private boolean virtualInMonth(Challenge c, LocalDate first, LocalDate last) {
        if (c.getState() == ChallengeState.ACTIVE) {
            return !LocalDate.ofInstant(c.getFirstSeenAt(), clock.getZone()).isAfter(last);
        }
        if (c.getClosedAt() == null) {
            return false;
        }
        LocalDate closed = LocalDate.ofInstant(c.getClosedAt(), clock.getZone());
        return !closed.isBefore(first) && !LocalDate.ofInstant(c.getFirstSeenAt(), clock.getZone()).isAfter(last);
    }

    private static List<ChallengeView> pick(List<Challenge> all, Map<Long, ChallengeView> byId,
                                            Predicate<Challenge> test) {
        return all.stream().filter(test).map(Challenge::getId).map(byId::get)
            .sorted(Comparator.comparing(ChallengeView::name)).toList();
    }

    private static <T> Mono<Optional<T>> optional(Mono<T> mono) {
        return mono.map(Optional::of).defaultIfEmpty(Optional.empty());
    }
}
