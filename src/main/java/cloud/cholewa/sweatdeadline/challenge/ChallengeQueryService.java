package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminTokenService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * Read side for the UI and the e-mail report: current challenges, one day's changes, one challenge's history and
 * the synchronisation state. Days are in {@code sweat-deadline.zone}.
 */
@Service
@RequiredArgsConstructor
public class ChallengeQueryService {

    private static final Comparator<ChallengeView> RISK_ORDER = Comparator
        .comparing((ChallengeView v) -> v.phase() != ChallengePhase.RUNNING)
        .thenComparing(v -> v.pace() != null && v.pace().paceRatio() != null ? v.pace().paceRatio() : BigDecimal.valueOf(-1),
            Comparator.reverseOrder())
        .thenComparing(ChallengeView::endDate, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(ChallengeView::name);

    private final ChallengeRepository challenges;
    private final ChallengeSnapshotRepository snapshots;
    private final SyncRunRepository runs;
    private final SyncService sync;
    private final GarminTokenService tokens;
    private final SyncProperties properties;
    private final Clock clock;

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Joined challenges that are upcoming or running, most at risk first: running ones by pace ratio, then the
     * others by end date. A challenge past its end date is left out even while it is still stored as active, until
     * the next synchronisation settles its final value.
     */
    public Mono<List<ChallengeView>> current() {
        LocalDate today = today();
        return challenges.findByState(ChallengeState.ACTIVE).collectList()
            .flatMap(list -> views(list, today))
            .map(views -> views.stream()
                .filter(view -> view.phase() != ChallengePhase.ENDED)
                .sorted(RISK_ORDER).toList());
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
            .filter(c -> c.getStartDate() != null && c.getEndDate() != null
                ? !c.getStartDate().isAfter(last) && !c.getEndDate().isBefore(first)
                : virtualInMonth(c, first, last))
            .collectList()
            .flatMap(list -> views(list, today))
            .map(views -> views.stream()
                .sorted(Comparator.comparing(ChallengeView::startDate, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(ChallengeView::name))
                .toList());
    }

    public Mono<ChallengeView> one(long id) {
        LocalDate today = today();
        return challenges.findById(id).flatMap(c -> views(List.of(c), today)).map(List::getFirst);
    }

    public Mono<ChallengeHistory> history(long id) {
        LocalDate today = today();
        return challenges.findById(id).flatMap(challenge -> snapshots.findByChallengeIdOrderBySyncedAt(id).collectList()
            .map(list -> new ChallengeHistory(
                ChallengeView.of(challenge, list.isEmpty() ? null : list.getLast(), today),
                ProgressCalculator.history(challenge, list, today))));
    }

    /**
     * What changed on {@code date}; for the e-mail report usually yesterday.
     */
    public Mono<DayChanges> day(LocalDate date) {
        LocalDate today = today();
        ZonedDateTime from = date.atStartOfDay(clock.getZone());
        Mono<List<SyncRunView>> dayRuns = runs
            .findByStartedAtGreaterThanEqualAndStartedAtLessThanOrderByStartedAt(from.toInstant(), from.plusDays(1).toInstant())
            .map(SyncRunView::of)
            .collectList();
        return challenges.findAll().collectList()
            .flatMap(all -> {
                List<Challenge> running = all.stream().filter(c -> runningOn(c, date)).toList();
                List<Long> ids = running.stream().map(Challenge::getId).toList();
                Mono<Map<Long, List<ChallengeSnapshot>>> upTo = ids.isEmpty()
                    ? Mono.just(Map.of())
                    : snapshots.findUpTo(ids, date).collectList()
                        .map(list -> list.stream().collect(Collectors.groupingBy(ChallengeSnapshot::getChallengeId)));
                return Mono.zip(upTo, views(all, today), dayRuns).map(t -> {
                    Map<Long, ChallengeView> byId = t.getT2().stream().collect(Collectors.toMap(ChallengeView::id, Function.identity()));
                    List<DayChanges.Entry> entries = running.stream()
                        .map(c -> new DayChanges.Entry(byId.get(c.getId()),
                            ProgressCalculator.day(c, t.getT1().getOrDefault(c.getId(), List.of()), date, today)))
                        .sorted(Comparator.comparing((DayChanges.Entry e) -> e.challenge().name()))
                        .toList();
                    return new DayChanges(date, entries,
                        pick(all, byId, c -> c.getJoinedSeenAt() != null
                            && LocalDate.ofInstant(c.getJoinedSeenAt(), clock.getZone()).equals(date)),
                        pick(all, byId, c -> c.getEarnedAt() != null && c.getEarnedAt().toLocalDate().equals(date)),
                        pick(all, byId, c -> date.equals(c.getEndDate()) && c.getState() != ChallengeState.LEFT),
                        t.getT3());
                });
            });
    }

    public Mono<SyncState> syncState() {
        Mono<SyncRunView> last = runs.findFirstByOrderByStartedAtDesc().map(SyncRunView::of);
        Mono<SyncRunView> lastSuccessful = lastBadgeRead().map(SyncRunView::of);
        return Mono.zip(tokens.connection(), optional(last), optional(lastSuccessful)).map(t -> {
            SyncRunView success = t.getT3().orElse(null);
            boolean stale = success == null || isStale(success.startedAt());
            return new SyncState(t.getT1(), t.getT1().loginNeeded(), sync.isRunning(), t.getT2().orElse(null), success, stale);
        });
    }

    /**
     * Whether the joined badge challenges were not read within {@code stale-after}. Freshness follows the badge
     * list only: a run that read just the virtual list does not make the data fresh.
     */
    public Mono<Boolean> stale() {
        return lastBadgeRead().map(run -> isStale(run.getStartedAt())).defaultIfEmpty(true);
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
        return snapshots.findLatest(list.stream().map(Challenge::getId).toList())
            .collectMap(ChallengeSnapshot::getChallengeId)
            .map(latest -> list.stream().map(c -> ChallengeView.of(c, latest.get(c.getId()), today)).toList());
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
        LocalDate closed = c.getClosedAt() != null ? LocalDate.ofInstant(c.getClosedAt(), clock.getZone()) : null;
        return closed != null && !closed.isBefore(first) && !LocalDate.ofInstant(c.getFirstSeenAt(), clock.getZone()).isAfter(last);
    }

    private static List<ChallengeView> pick(List<Challenge> all, Map<Long, ChallengeView> byId,
                                            Predicate<Challenge> test) {
        return all.stream().filter(test).map(c -> byId.get(c.getId()))
            .sorted(Comparator.comparing(ChallengeView::name)).toList();
    }

    private static <T> Mono<Optional<T>> optional(Mono<T> mono) {
        return mono.map(Optional::of).defaultIfEmpty(Optional.empty());
    }
}
