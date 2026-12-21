package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminChallengeClient;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import cloud.cholewa.sweatdeadline.garmin.GarminProperties;
import cloud.cholewa.sweatdeadline.challenge.SnapshotWriter.Written;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.util.retry.Retry;

/**
 * One synchronisation: reads the joined challenges from Garmin, stores a snapshot of each running one, takes the
 * final value of those that ended, and records the run (docs/domain/challenges.md, "Synchronisation").
 *
 * <p>Garmin is read first, then everything is written in one transaction. A list that could not be read changes
 * nothing: its challenges keep their last snapshot and are never marked ended or left.
 */
@Slf4j
@Service
public class SyncService {

    private static final int ERROR_LENGTH = 500;
    /** The outcomes that count as an attempt to read the list of challenges not joined. */
    private static final List<SourceStatus> ATTEMPTED = List.of(SourceStatus.OK, SourceStatus.FAILED);
    private static final int BUSY_ATTEMPTS = 60;
    private static final Duration BUSY_WAIT = Duration.ofSeconds(2);

    private final GarminChallengeClient garmin;
    private final ChallengeRepository challenges;
    private final SnapshotWriter snapshots;
    private final AvailableChallengeService availableChallenges;
    private final SyncRunRepository runs;
    private final TransactionalOperator transaction;
    private final SyncProperties properties;
    private final int completedPageSize;
    private final int completedMaxPages;
    private final WatchMonitor watch;
    private final GarminBackoff backoff;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    public SyncService(
        GarminChallengeClient garmin,
        ChallengeRepository challenges,
        SnapshotWriter snapshots,
        AvailableChallengeService availableChallenges,
        SyncRunRepository runs,
        TransactionalOperator transaction,
        SyncProperties properties,
        GarminProperties garminProperties,
        WatchMonitor watch,
        GarminBackoff backoff,
        Clock clock
    ) {
        this.garmin = garmin;
        this.challenges = challenges;
        this.snapshots = snapshots;
        this.availableChallenges = availableChallenges;
        this.runs = runs;
        this.transaction = transaction;
        this.properties = properties;
        this.completedPageSize = garminProperties.completedPageSize();
        this.completedMaxPages = garminProperties.completedMaxPages();
        this.watch = watch;
        this.backoff = backoff;
        this.clock = clock;
    }

    public boolean isRunning() {
        return running.get();
    }

    /**
     * Runs a synchronisation and completes when it is recorded.
     *
     * @throws SyncRejectedException when another synchronisation is running
     */
    public Mono<SyncRun> synchronise(SyncTrigger trigger) {
        return synchronise(trigger, null);
    }

    /** As {@link #synchronise(SyncTrigger)} with the watch upload time already read; null reads it first. */
    Mono<SyncRun> synchronise(SyncTrigger trigger, Instant uploaded) {
        return Mono.defer(() -> launch(trigger, uploaded, true));
    }

    /** As {@link #synchronise(SyncTrigger)}, waiting for a running synchronisation to end first. */
    public Mono<SyncRun> synchroniseWhenIdle(SyncTrigger trigger) {
        return synchronise(trigger).retryWhen(whileBusy());
    }

    private static Retry whileBusy() {
        return Retry.fixedDelay(BUSY_ATTEMPTS, BUSY_WAIT)
            .filter(SyncRejectedException.class::isInstance)
            .onRetryExhaustedThrow((spec, signal) -> signal.failure());
    }

    /**
     * Starts a synchronisation in the background unless one ran within {@code min-interval}; returns the run as
     * started. Used on demand and at start-up.
     */
    public Mono<SyncRun> start(SyncTrigger trigger) {
        return runs.findFirstByOrderByStartedAtDesc()
            .map(this::notBefore)
            .filter(this::inFuture)
            .flatMap(SyncService::rejectTooSoon)
            .switchIfEmpty(Mono.defer(() -> launch(trigger, null, false)));
    }

    /**
     * Runs a synchronisation on its own subscription, so a caller that goes away (a client disconnecting during
     * {@code POST /api/sync}) neither stops it half-way nor leaves the "running" flag set. The flag is released
     * before the result is handed out.
     */
    private Mono<SyncRun> launch(SyncTrigger trigger, Instant uploaded, boolean untilFinished) {
        if (!running.compareAndSet(false, true)) {
            return Mono.error(SyncRejectedException.inProgress());
        }
        Sinks.One<SyncRun> started = Sinks.one();
        Sinks.One<SyncRun> finished = Sinks.one();
        startRun(trigger)
            .doOnNext(started::tryEmitValue)
            .flatMap(run -> execute(run, uploaded))
            .subscribe(run -> succeeded(finished, run), error -> failed(trigger, started, finished, error));
        return untilFinished ? finished.asMono() : started.asMono();
    }

    private void succeeded(Sinks.One<SyncRun> finished, SyncRun run) {
        running.set(false);
        finished.tryEmitValue(run);
    }

    private void failed(SyncTrigger trigger, Sinks.One<SyncRun> started, Sinks.One<SyncRun> finished, Throwable error) {
        running.set(false);
        log.error("Synchronisation ({}) failed", trigger, error);
        started.tryEmitError(error);
        finished.tryEmitError(error);
    }

    private Instant notBefore(SyncRun last) {
        return last.getStartedAt().plus(properties.minInterval());
    }

    private boolean inFuture(Instant instant) {
        return instant.isAfter(clock.instant());
    }

    private static Mono<SyncRun> rejectTooSoon(Instant notBefore) {
        return Mono.error(SyncRejectedException.tooSoon(notBefore));
    }

    /**
     * Marks runs left RUNNING by a stopped application as failed.
     */
    public Mono<Long> closeInterrupted() {
        if (running.get()) {
            return Mono.just(0L);
        }
        return runs.findByStatus(SyncStatus.RUNNING)
            .map(this::interrupted)
            .flatMap(runs::save)
            .count();
    }

    private SyncRun interrupted(SyncRun run) {
        return run.toBuilder()
            .status(SyncStatus.FAILED)
            .finishedAt(clock.instant())
            .errorCode("INTERRUPTED")
            .error("The application stopped during the synchronisation")
            .build();
    }

    private Mono<SyncRun> startRun(SyncTrigger trigger) {
        return runs.save(SyncRun.builder().trigger(trigger).startedAt(clock.instant()).status(SyncStatus.RUNNING).build());
    }

    private Mono<SyncRun> execute(SyncRun run, Instant uploaded) {
        return Mono.justOrEmpty(uploaded)
            .switchIfEmpty(watch.lastUpload())
            .map(time -> withUpload(run, time))
            .defaultIfEmpty(run)
            .flatMap(this::readAll);
    }

    private static SyncRun withUpload(SyncRun run, Instant uploaded) {
        return run.toBuilder().watchUploadedAt(uploaded).build();
    }

    private Mono<SyncRun> readAll(SyncRun run) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        return read(ChallengeSource.BADGE, garmin.joinedBadgeChallenges(), null)
            .flatMap(badge -> readVirtualAndApply(run, badge, now, today))
            .onErrorResume(error -> failUnexpectedly(run, error));
    }

    private Mono<SyncRun> readVirtualAndApply(SyncRun run, SourceRead badge, Instant now, LocalDate today) {
        return read(ChallengeSource.VIRTUAL, garmin.joinedVirtualChallenges(), badge)
            .flatMap(virtual -> readAdHocAndApply(run, List.of(badge, virtual), now, today));
    }

    private Mono<SyncRun> readAdHocAndApply(SyncRun run, List<SourceRead> earlier, Instant now, LocalDate today) {
        Mono<List<GarminChallenge>> call = awaitedWeeks(today).flatMap(garmin::joinedAdHocChallenges);
        return read(ChallengeSource.AD_HOC, call, earlier.getLast())
            .flatMap(adHoc -> withAvailable(run, withAdHoc(earlier, adHoc), now, today))
            .flatMap(this::apply);
    }

    private Mono<Pass> withAvailable(SyncRun run, List<SourceRead> reads, Instant now, LocalDate today) {
        return readAvailable(reads.getLast(), now)
            .map(available -> Pass.of(run, reads, available, now, today));
    }

    /**
     * The badge challenges the owner has not joined: at most every {@code available-interval}, and never after a
     * failure that makes further requests pointless. Its failure changes nothing else: the joined challenges are
     * complete without it.
     */
    private Mono<AvailableRead> readAvailable(SourceRead earlier, Instant now) {
        if (stopsFurtherReads(earlier)) {
            return Mono.just(AvailableRead.skipped());
        }
        return availableDue(now)
            .flatMap(this::fetchWhenDue);
    }

    private Mono<Boolean> availableDue(Instant now) {
        return runs.findFirstByAvailableStatusInOrderByStartedAtDesc(ATTEMPTED)
            .map(last -> dueSince(last, now))
            .defaultIfEmpty(true);
    }

    private boolean dueSince(SyncRun lastRead, Instant now) {
        return !lastRead.getStartedAt().plus(properties.availableInterval()).isAfter(now);
    }

    private Mono<AvailableRead> fetchWhenDue(boolean due) {
        return due ? fetchAvailable() : Mono.just(AvailableRead.notDue());
    }

    private Mono<AvailableRead> fetchAvailable() {
        return garmin.availableBadgeChallenges()
            .doOnNext(items -> log.info("Garmin lists {} badge challenges not joined", items.size()))
            .map(AvailableRead::ok)
            .onErrorResume(GarminException.class, SyncService::failedAvailable);
    }

    private static Mono<AvailableRead> failedAvailable(GarminException e) {
        log.warn("Reading the badge challenges not joined failed: {} ({})", e.getMessage(), e.getFailure());
        return Mono.just(AvailableRead.failed(e));
    }

    private Mono<Void> storeAvailable(Pass pass) {
        if (pass.available().status() != SourceStatus.OK) {
            return Mono.empty();
        }
        return availableChallenges.store(pass.available().items(), pass.now());
    }

    /** Garmin's ids of the ended weeks whose final place is still to be read. */
    private Mono<Set<String>> awaitedWeeks(LocalDate today) {
        return challenges.findAll()
            .filter(challenge -> WeeklyResult.awaited(challenge, today))
            .map(Challenge::getGarminUuid)
            .collect(Collectors.toSet());
    }

    private static List<SourceRead> withAdHoc(List<SourceRead> earlier, SourceRead adHoc) {
        List<SourceRead> all = new ArrayList<>(earlier);
        all.add(adHoc);
        return all;
    }

    private Mono<SyncRun> failUnexpectedly(SyncRun run, Throwable error) {
        log.error("Synchronisation {} failed unexpectedly", run.getId(), error);
        return finish(run.toBuilder()
            .status(SyncStatus.FAILED)
            .errorCode("INTERNAL")
            .error(truncate(error.getClass().getSimpleName() + ": " + error.getMessage())));
    }

    /**
     * Reads one list; skipped when an earlier read failed in a way that makes further requests pointless.
     */
    private Mono<SourceRead> read(ChallengeSource source, Mono<List<GarminChallenge>> call, SourceRead earlier) {
        if (stopsFurtherReads(earlier)) {
            return Mono.just(new SourceRead(source, SourceStatus.SKIPPED, List.of(), null));
        }
        return call
            .map(items -> SourceRead.ok(source, items))
            .onErrorResume(GarminException.class, e -> failedRead(source, e));
    }

    /** An earlier read that failed in a way that makes more requests pointless, or was itself skipped for that. */
    private static boolean stopsFurtherReads(SourceRead earlier) {
        if (earlier == null) {
            return false;
        }
        if (earlier.status() == SourceStatus.SKIPPED) {
            return true;
        }
        return earlier.failure() != null && earlier.failure().getFailure().stopsSynchronisation();
    }

    private static Mono<SourceRead> failedRead(ChallengeSource source, GarminException e) {
        log.warn("Reading {} challenges failed: {} ({})", source, e.getMessage(), e.getFailure());
        return Mono.just(new SourceRead(source, SourceStatus.FAILED, List.of(), e));
    }

    private static boolean joined(GarminChallenge item) {
        return item.uuid() != null && !Boolean.FALSE.equals(item.userJoined());
    }

    private Mono<SyncRun> apply(Pass pass) {
        if (pass.succeeded().isEmpty()) {
            return storeAvailable(pass).then(Mono.defer(() -> failedRun(pass)));
        }
        return Flux.fromIterable(pass.succeeded())
            .map(SourceRead::source)
            .concatMap(this::firstImport)
            .collectMap(Map.Entry::getKey, Map.Entry::getValue)
            .zipWith(challenges.findAll().collectList())
            .flatMap(tuple -> apply(pass, tuple.getT1(), byKey(tuple.getT2())));
    }

    private Mono<SyncRun> failedRun(Pass pass) {
        return finish(withSources(pass).status(SyncStatus.FAILED), firstFailure(pass.reads(), null));
    }

    private Mono<SyncRun> apply(Pass pass, Map<ChallengeSource, Boolean> firstImport, Map<String, Challenge> known) {
        List<Challenge> vanished = vanished(pass.succeeded(), known);
        return resolveVanished(vanished)
            .flatMap(resolution -> store(pass, new Known(known, firstImport, vanished), resolution));
    }

    private Mono<SyncRun> store(Pass pass, Known known, Resolution resolution) {
        return transaction.transactional(write(pass, known, resolution))
            .flatMap(written -> finish(pass, resolution, written));
    }

    private Mono<SyncRun> finish(Pass pass, Resolution resolution, Counts counts) {
        boolean complete = pass.succeeded().size() == pass.reads().size() && resolution.failure() == null;
        return finish(withSources(pass)
            .status(complete ? SyncStatus.OK : SyncStatus.PARTIAL)
            .challenges(counts.challenges())
            .snapshots(counts.written().snapshots())
            .changed(counts.written().changed()), firstFailure(pass.reads(), resolution.failure()));
    }

    private Mono<Map.Entry<ChallengeSource, Boolean>> firstImport(ChallengeSource source) {
        Mono<Boolean> seenBefore = switch (source) {
            case BADGE -> runs.existsByBadgeStatus(SourceStatus.OK);
            case VIRTUAL -> runs.existsByVirtualStatus(SourceStatus.OK);
            case AD_HOC -> runs.existsByAdHocStatus(SourceStatus.OK);
        };
        return seenBefore.map(seen -> Map.entry(source, !seen));
    }

    private static Map<String, Challenge> byKey(List<Challenge> all) {
        return all.stream().collect(Collectors.toMap(SyncService::key, challenge -> challenge));
    }

    private static List<Challenge> vanished(List<SourceRead> succeeded, Map<String, Challenge> known) {
        Set<String> listed = new HashSet<>();
        Set<ChallengeSource> readSources = new HashSet<>();
        for (SourceRead read : succeeded) {
            readSources.add(read.source());
            read.items().forEach(item -> listed.add(key(read.source(), item.uuid())));
        }
        return known.values().stream()
            .filter(SyncService::active)
            .filter(c -> readSources.contains(c.getSource()))
            .filter(c -> !listed.contains(key(c)))
            .toList();
    }

    private static boolean active(Challenge challenge) {
        return challenge.getState() == ChallengeState.ACTIVE;
    }

    /**
     * Finds the final value of challenges gone from their joined list: in the list of ended challenges first, then
     * (badge challenges) one by one. A failed read leaves them unresolved, i.e. unchanged.
     */
    private Mono<Resolution> resolveVanished(List<Challenge> vanished) {
        if (vanished.isEmpty()) {
            return Mono.just(new Resolution(Map.of(), Map.of(), null));
        }
        Set<String> wanted = vanished.stream().filter(SyncService::inEndedList).map(Challenge::getGarminUuid)
            .collect(Collectors.toSet());
        Mono<Map<String, GarminChallenge>> ended = wanted.isEmpty()
            ? Mono.just(Map.of())
            : readCompleted(wanted, 1, 1, new HashMap<>(), new HashSet<>());
        return ended
            .flatMap(completed -> withDetails(vanished, completed))
            .onErrorResume(GarminException.class, e -> unresolved(vanished, e));
    }

    /** The ended list holds badge and virtual challenges; a weekly ad-hoc one is never in it. */
    private static boolean inEndedList(Challenge challenge) {
        return challenge.getSource() != ChallengeSource.AD_HOC;
    }

    private Mono<Resolution> withDetails(List<Challenge> vanished, Map<String, GarminChallenge> completed) {
        return Flux.fromIterable(vanished)
            .filter(c -> needsDetail(c, completed))
            .map(Challenge::getGarminUuid)
            .concatMap(this::detail)
            .collectMap(Map.Entry::getKey, Map.Entry::getValue)
            .map(details -> new Resolution(completed, details, null));
    }

    private static boolean needsDetail(Challenge challenge, Map<String, GarminChallenge> completed) {
        return challenge.getSource() == ChallengeSource.BADGE && !completed.containsKey(challenge.getGarminUuid());
    }

    /** The detail of one badge challenge; empty when Garmin no longer knows it. */
    private Mono<Map.Entry<String, Optional<GarminChallenge>>> detail(String uuid) {
        return garmin.badgeChallenge(uuid)
            .map(Optional::of)
            .onErrorResume(GarminException.class, SyncService::emptyWhenNotFound)
            .map(found -> Map.entry(uuid, found));
    }

    private static Mono<Optional<GarminChallenge>> emptyWhenNotFound(GarminException e) {
        if (e.getFailure() == GarminFailure.NOT_FOUND) {
            return Mono.just(Optional.empty());
        }
        return Mono.error(e);
    }

    private static Mono<Resolution> unresolved(List<Challenge> vanished, GarminException e) {
        log.warn("Final values of {} ended challenges could not be read: {}", vanished.size(), e.getMessage());
        return Mono.just(new Resolution(Map.of(), Map.of(), e));
    }

    /**
     * Pages through the ended challenges (oldest first) until every wanted one is found, a page is short, a page
     * brings nothing new, or {@code completed-max-pages} is reached. Pages advance by entries ({@code start} is
     * 1-based); whether Garmin counts entries or pages is not verified, hence the "nothing new" guard.
     */
    private Mono<Map<String, GarminChallenge>> readCompleted(
        Set<String> wanted, int start, int page, Map<String, GarminChallenge> found, Set<String> seen) {
        return garmin.completedBadgeChallenges(start)
            .flatMap(items -> nextPage(new Paging(wanted, start, page, found, seen), items));
    }

    private Mono<Map<String, GarminChallenge>> nextPage(Paging paging, List<GarminChallenge> items) {
        boolean anythingNew = collect(paging, items);
        if (!anythingNew && !items.isEmpty()) {
            log.warn("Page {} of the ended Garmin challenges repeated earlier entries; paging stopped", paging.page());
        }
        boolean done = paging.found().keySet().containsAll(paging.wanted()) || items.size() < completedPageSize
            || !anythingNew || paging.page() >= completedMaxPages;
        if (done) {
            return Mono.just(paging.found());
        }
        return readCompleted(paging.wanted(), paging.start() + completedPageSize, paging.page() + 1, paging.found(),
            paging.seen());
    }

    /** Adds the wanted entries of one page; whether the page brought any entry not seen before. */
    private static boolean collect(Paging paging, List<GarminChallenge> items) {
        boolean anythingNew = false;
        for (GarminChallenge item : items) {
            if (item.uuid() != null && paging.seen().add(item.uuid())) {
                anythingNew = true;
                if (paging.wanted().contains(item.uuid())) {
                    paging.found().put(item.uuid(), item);
                }
            }
        }
        return anythingNew;
    }

    private Mono<Counts> write(Pass pass, Known known, Resolution resolution) {
        List<Mono<Written>> steps = new ArrayList<>();
        int listed = 0;
        for (SourceRead read : pass.succeeded()) {
            Map<String, GarminChallenge> unique = new LinkedHashMap<>();
            read.items().forEach(item -> unique.putIfAbsent(item.uuid(), item));
            listed += unique.size();
            boolean firstImport = known.firstImport().get(read.source());
            for (GarminChallenge item : unique.values()) {
                Challenge existing = known.challenges().get(key(read.source(), item.uuid()));
                if (!finalRecorded(existing)) {
                    steps.add(upsertListed(pass, read.source(), item, existing, firstImport));
                }
            }
        }
        if (pass.available().status() == SourceStatus.OK) {
            steps.add(availableChallenges.store(pass.available().items(), pass.now()).thenReturn(Written.NOTHING));
        }
        if (resolution.failure() == null) {
            known.vanished().forEach(c -> steps.add(close(pass, c, resolution)));
        }
        int challengeCount = listed;
        return Flux.concat(steps).reduce(Written.NOTHING, Written::plus)
            .map(written -> new Counts(challengeCount, written));
    }

    /**
     * Saves the challenge as listed and, unless it has not started yet, its snapshot. Returns snapshots written.
     */
    private Mono<Written> upsertListed(Pass pass, ChallengeSource source, GarminChallenge item, Challenge existing,
                                       boolean firstImport) {
        Challenge listed = listed(pass.now(), source, item, existing, firstImport);
        boolean settled = settled(listed, item, pass.now());
        Challenge challenge = settled ? asFinal(listed, pass.now()) : stillClosed(listed, existing);
        SnapshotSource snapshotSource = settled ? SnapshotSource.COMPLETED : SnapshotSource.LIST;
        if (existing == null && challenge.getUnit() == ChallengeUnit.UNKNOWN) {
            log.warn("Challenge {} uses Garmin unit {} whose scale is not verified; raw values are shown",
                item.uuid(), item.badgeUnitId());
        }
        boolean upcoming = challenge.getStartDate() != null && pass.today().isBefore(challenge.getStartDate());
        boolean withSnapshot = !upcoming && item.badgeProgressValue() != null;
        return challenges.save(challenge)
            .flatMap(saved -> saveSnapshot(pass, saved, item, snapshotSource, withSnapshot));
    }

    /** A week of steps closed before its result is final stays closed while it is read again. */
    private static Challenge stillClosed(Challenge listed, Challenge existing) {
        if (existing == null || listed.getSource() != ChallengeSource.AD_HOC || existing.getState() != ChallengeState.ENDED) {
            return listed;
        }
        return listed.toBuilder()
            .state(ChallengeState.ENDED)
            .closedAt(existing.getClosedAt())
            .finalSource(existing.getFinalSource())
            .build();
    }

    /** A final result is kept as it is, even while Garmin still lists the week. */
    private static boolean finalRecorded(Challenge existing) {
        return existing != null && existing.getRankingFinalAt() != null;
    }

    /** Whether this reading of a weekly ranking is the final one. */
    private boolean settled(Challenge challenge, GarminChallenge item, Instant now) {
        return item.standing() != null && item.standing().complete()
            && WeeklyResult.settled(challenge.getEndDate(), LocalDateTime.ofInstant(now, clock.getZone()),
            properties.rankingSettledAt());
    }

    private static Challenge asFinal(Challenge challenge, Instant now) {
        return challenge.toBuilder()
            .state(ChallengeState.ENDED)
            .closedAt(now)
            .finalSource(FinalSource.COMPLETED)
            .rankingFinalAt(now)
            .build();
    }

    private static Challenge listed(Instant now, ChallengeSource source, GarminChallenge item, Challenge existing,
                                    boolean firstImport) {
        LocalDateTime earnedAt = ChallengeMapper.dateTime(item.badgeEarnedDate());
        if (earnedAt == null && existing != null) {
            earnedAt = existing.getEarnedAt();
        }
        return ChallengeMapper.describe(builder(now, source, item, existing, firstImport), item)
            .state(ChallengeState.ACTIVE)
            .lastSeenAt(now)
            .earnedAt(earnedAt)
            .closedAt(null)
            .finalSource(null)
            .build();
    }

    private static Challenge.ChallengeBuilder builder(Instant now, ChallengeSource source, GarminChallenge item,
                                                      Challenge existing, boolean firstImport) {
        if (existing != null) {
            return existing.toBuilder();
        }
        // challenges found by the first import were joined at an unknown time
        Instant joinedSeenAt = firstImport ? null : now;
        return Challenge.builder().source(source).garminUuid(item.uuid()).firstSeenAt(now).joinedSeenAt(joinedSeenAt);
    }

    private Mono<Written> saveSnapshot(Pass pass, Challenge saved, GarminChallenge item, SnapshotSource source,
                                       boolean wanted) {
        if (!wanted) {
            return Mono.just(Written.NOTHING);
        }
        return snapshots.write(new SnapshotWriter.Reading(pass.run().getId(), pass.now(), pass.today(), saved, item, source));
    }

    /**
     * Applies what was found about a challenge gone from its joined list. Returns snapshots written.
     */
    private Mono<Written> close(Pass pass, Challenge challenge, Resolution resolution) {
        LocalDate today = pass.today();
        GarminChallenge completed = resolution.completed().get(challenge.getGarminUuid());
        Optional<GarminChallenge> detail = resolution.details().getOrDefault(challenge.getGarminUuid(), Optional.empty());
        if (completed != null) {
            return closeWithFinal(pass, challenge, completed, FinalSource.COMPLETED, SnapshotSource.COMPLETED);
        }
        if (detail.isPresent()) {
            GarminChallenge item = detail.get();
            LocalDate end = ChallengeMapper.date(item.endDate());
            if (end != null && end.isBefore(today)) {
                return closeWithFinal(pass, challenge, item, FinalSource.DETAIL, SnapshotSource.DETAIL);
            }
            if (!Boolean.FALSE.equals(item.userJoined())) {
                log.warn("Challenge {} is missing from the joined list but Garmin still reports it joined and running; "
                    + "left unchanged", challenge.getGarminUuid());
                return Mono.just(Written.NOTHING);
            }
        }
        boolean ended = (challenge.getEndDate() != null && challenge.getEndDate().isBefore(today)) || challenge.getEarnedAt() != null;
        if (ended) {
            log.warn("Final value of ended challenge {} not found at Garmin; its last reading is kept", challenge.getGarminUuid());
        }
        return challenges.save(challenge.toBuilder()
                .state(ended ? ChallengeState.ENDED : ChallengeState.LEFT)
                .closedAt(pass.now())
                .finalSource(ended ? FinalSource.LAST_SNAPSHOT : null)
                .build())
            .thenReturn(Written.NOTHING);
    }

    private Mono<Written> closeWithFinal(Pass pass, Challenge challenge, GarminChallenge item, FinalSource finalSource,
                                         SnapshotSource snapshotSource) {
        LocalDateTime earnedAt = ChallengeMapper.dateTime(item.badgeEarnedDate());
        Challenge closed = challenge.toBuilder()
            .state(ChallengeState.ENDED)
            .earnedAt(earnedAt != null ? earnedAt : challenge.getEarnedAt())
            .closedAt(pass.now())
            .finalSource(finalSource)
            .build();
        boolean withSnapshot = item.badgeProgressValue() != null;
        return challenges.save(closed)
            .flatMap(saved -> saveSnapshot(pass, saved, item, snapshotSource, withSnapshot));
    }

    private static SyncRun.SyncRunBuilder withSources(Pass pass) {
        SyncRun.SyncRunBuilder builder = pass.run().toBuilder()
            .availableStatus(pass.available().status())
            .availableErrorCode(pass.available().errorCode());
        for (SourceRead read : pass.reads()) {
            switch (read.source()) {
                case BADGE -> builder.badgeStatus(read.status()).badgeErrorCode(read.errorCode());
                case VIRTUAL -> builder.virtualStatus(read.status()).virtualErrorCode(read.errorCode());
                case AD_HOC -> builder.adHocStatus(read.status()).adHocErrorCode(read.errorCode());
            }
        }
        return builder;
    }

    private static boolean present(GarminException failure) {
        return failure != null;
    }

    private static GarminException firstFailure(List<SourceRead> reads, GarminException resolutionFailure) {
        return reads.stream().map(SourceRead::failure).filter(SyncService::present).findFirst().orElse(resolutionFailure);
    }

    private Mono<SyncRun> finish(SyncRun.SyncRunBuilder builder, GarminException failure) {
        if (failure != null) {
            builder.errorCode(failure.getFailure().name()).error(truncate(failure.getMessage()));
        }
        return finish(builder);
    }

    private Mono<SyncRun> finish(SyncRun.SyncRunBuilder builder) {
        return runs.save(builder.finishedAt(clock.instant()).build())
            .doOnNext(backoff::recordOutcome)
            .doOnNext(SyncService::logFinished);
    }

    private static void logFinished(SyncRun run) {
        String counts = run.getChallenges() != null
            ? ", %d challenges, %d snapshots, %d changed".formatted(run.getChallenges(), run.getSnapshots(), run.getChanged())
            : "";
        String error = run.getErrorCode() != null ? ", " + run.getErrorCode() + ": " + run.getError() : "";
        log.info("Synchronisation {} ({}) finished: {}{}{}", run.getId(), run.getTrigger(), run.getStatus(), counts, error);
    }

    private static String key(Challenge challenge) {
        return key(challenge.getSource(), challenge.getGarminUuid());
    }

    private static String key(ChallengeSource source, String uuid) {
        return source + ":" + uuid;
    }

    private static String truncate(String text) {
        return text == null || text.length() <= ERROR_LENGTH ? text : text.substring(0, ERROR_LENGTH);
    }

    private record SourceRead(ChallengeSource source, SourceStatus status, List<GarminChallenge> items, GarminException failure) {

        static SourceRead ok(ChallengeSource source, List<GarminChallenge> items) {
            return new SourceRead(source, SourceStatus.OK, items.stream().filter(SyncService::joined).toList(), null);
        }

        boolean succeeded() {
            return status == SourceStatus.OK;
        }

        String errorCode() {
            return failure == null ? null : failure.getFailure().name();
        }
    }

    /** One synchronisation's run, list reads and clock. */
    private record Pass(SyncRun run, List<SourceRead> reads, List<SourceRead> succeeded, AvailableRead available,
                        Instant now, LocalDate today) {

        static Pass of(SyncRun run, List<SourceRead> reads, AvailableRead available, Instant now, LocalDate today) {
            return new Pass(run, reads, reads.stream().filter(SourceRead::succeeded).toList(), available, now, today);
        }
    }

    /** The list of challenges not joined; a null status means it was not due. */
    private record AvailableRead(SourceStatus status, List<GarminChallenge> items, GarminException failure) {

        static AvailableRead ok(List<GarminChallenge> items) {
            return new AvailableRead(SourceStatus.OK, items, null);
        }

        static AvailableRead failed(GarminException failure) {
            return new AvailableRead(SourceStatus.FAILED, List.of(), failure);
        }

        static AvailableRead skipped() {
            return new AvailableRead(SourceStatus.SKIPPED, List.of(), null);
        }

        static AvailableRead notDue() {
            return new AvailableRead(null, List.of(), null);
        }

        String errorCode() {
            return failure == null ? null : failure.getFailure().name();
        }
    }

    /** Stored challenges by key, whether each read list is imported for the first time, and those gone. */
    private record Known(Map<String, Challenge> challenges, Map<ChallengeSource, Boolean> firstImport,
                         List<Challenge> vanished) {
    }

    /** State of paging through the ended challenges. */
    private record Paging(Set<String> wanted, int start, int page, Map<String, GarminChallenge> found, Set<String> seen) {
    }

    private record Resolution(Map<String, GarminChallenge> completed, Map<String, Optional<GarminChallenge>> details,
                              GarminException failure) {
    }

    private record Counts(int challenges, Written written) {
    }
}
