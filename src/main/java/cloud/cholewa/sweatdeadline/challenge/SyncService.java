package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminChallengeClient;
import cloud.cholewa.sweatdeadline.garmin.GarminException;
import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import cloud.cholewa.sweatdeadline.garmin.GarminProperties;
import cloud.cholewa.sweatdeadline.garmin.model.GarminChallenge;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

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

    private final GarminChallengeClient garmin;
    private final ChallengeRepository challenges;
    private final ChallengeSnapshotRepository snapshots;
    private final SyncRunRepository runs;
    private final TransactionalOperator transaction;
    private final SyncProperties properties;
    private final int completedPageSize;
    private final int completedMaxPages;
    private final DayClosing dayClosing;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean();

    public SyncService(
        GarminChallengeClient garmin,
        ChallengeRepository challenges,
        ChallengeSnapshotRepository snapshots,
        SyncRunRepository runs,
        TransactionalOperator transaction,
        SyncProperties properties,
        GarminProperties garminProperties,
        DayClosing dayClosing,
        Clock clock
    ) {
        this.garmin = garmin;
        this.challenges = challenges;
        this.snapshots = snapshots;
        this.runs = runs;
        this.transaction = transaction;
        this.properties = properties;
        this.completedPageSize = garminProperties.completedPageSize();
        this.completedMaxPages = garminProperties.completedMaxPages();
        this.dayClosing = dayClosing;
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
        return Mono.defer(() -> launch(trigger, true));
    }

    /**
     * Starts a synchronisation in the background unless one ran within {@code min-interval}; returns the run as
     * started. Used on demand and at start-up.
     */
    public Mono<SyncRun> start(SyncTrigger trigger) {
        return runs.findFirstByOrderByStartedAtDesc()
            .filter(last -> last.getStartedAt().plus(properties.minInterval()).isAfter(clock.instant()))
            .flatMap(last -> Mono.<SyncRun>error(SyncRejectedException.tooSoon(last.getStartedAt().plus(properties.minInterval()))))
            .switchIfEmpty(Mono.defer(() -> launch(trigger, false)));
    }

    /**
     * Runs a synchronisation on its own subscription, so a caller that goes away (a client disconnecting during
     * {@code POST /api/sync}) neither stops it half-way nor leaves the "running" flag set. The flag is released
     * before the result is handed out.
     */
    private Mono<SyncRun> launch(SyncTrigger trigger, boolean untilFinished) {
        if (!running.compareAndSet(false, true)) {
            return Mono.error(SyncRejectedException.inProgress());
        }
        Sinks.One<SyncRun> started = Sinks.one();
        Sinks.One<SyncRun> finished = Sinks.one();
        startRun(trigger)
            .doOnNext(started::tryEmitValue)
            .flatMap(this::execute)
            .subscribe(
                run -> {
                    running.set(false);
                    finished.tryEmitValue(run);
                },
                error -> {
                    running.set(false);
                    log.error("Synchronisation ({}) failed", trigger, error);
                    started.tryEmitError(error);
                    finished.tryEmitError(error);
                });
        return untilFinished ? finished.asMono() : started.asMono();
    }

    /**
     * Marks runs left RUNNING by a stopped application as failed.
     */
    public Mono<Long> closeInterrupted() {
        if (running.get()) {
            return Mono.just(0L);
        }
        return runs.findByStatus(SyncStatus.RUNNING)
            .flatMap(run -> runs.save(run.toBuilder()
                .status(SyncStatus.FAILED)
                .finishedAt(clock.instant())
                .errorCode("INTERRUPTED")
                .error("The application stopped during the synchronisation")
                .build()))
            .count();
    }

    private Mono<SyncRun> startRun(SyncTrigger trigger) {
        return runs.save(SyncRun.builder().trigger(trigger).startedAt(clock.instant()).status(SyncStatus.RUNNING).build());
    }

    private Mono<SyncRun> execute(SyncRun run) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        return read(ChallengeSource.BADGE, garmin.joinedBadgeChallenges(), null)
            .flatMap(badge -> read(ChallengeSource.VIRTUAL, garmin.joinedVirtualChallenges(), badge)
                .flatMap(virtual -> apply(run, List.of(badge, virtual), now, today)))
            .onErrorResume(error -> {
                log.error("Synchronisation {} failed unexpectedly", run.getId(), error);
                return finish(run.toBuilder()
                    .status(SyncStatus.FAILED)
                    .errorCode("INTERNAL")
                    .error(truncate(error.getClass().getSimpleName() + ": " + error.getMessage())));
            });
    }

    /**
     * Reads one list; skipped when an earlier read failed in a way that makes further requests pointless.
     */
    private Mono<SourceRead> read(ChallengeSource source, Mono<List<GarminChallenge>> call, SourceRead earlier) {
        if (earlier != null && earlier.failure() != null && earlier.failure().getFailure().stopsSynchronisation()) {
            return Mono.just(new SourceRead(source, SourceStatus.SKIPPED, List.of(), null));
        }
        return call
            .map(items -> new SourceRead(source, SourceStatus.OK, joinedOnly(items), null))
            .onErrorResume(GarminException.class, e -> {
                log.warn("Reading {} challenges failed: {} ({})", source, e.getMessage(), e.getFailure());
                return Mono.just(new SourceRead(source, SourceStatus.FAILED, List.of(), e));
            });
    }

    private static List<GarminChallenge> joinedOnly(List<GarminChallenge> items) {
        return items.stream()
            .filter(item -> item.uuid() != null && !Boolean.FALSE.equals(item.userJoined()))
            .toList();
    }

    private Mono<SyncRun> apply(SyncRun run, List<SourceRead> reads, Instant now, LocalDate today) {
        List<SourceRead> succeeded = reads.stream().filter(r -> r.status() == SourceStatus.OK).toList();
        if (succeeded.isEmpty()) {
            return finish(withSources(run, reads).status(SyncStatus.FAILED), firstFailure(reads, null));
        }
        return Flux.fromIterable(succeeded)
            .concatMap(read -> firstImport(read.source()).map(first -> Map.entry(read.source(), first)))
            .collectMap(Map.Entry::getKey, Map.Entry::getValue)
            .zipWith(challenges.findAll().collectList())
            .flatMap(tuple -> {
                Map<ChallengeSource, Boolean> firstImport = tuple.getT1();
                Map<String, Challenge> known = tuple.getT2().stream()
                    .collect(Collectors.toMap(c -> key(c.getSource(), c.getGarminUuid()), Function.identity()));
                List<Challenge> vanished = vanished(succeeded, known.values());
                return resolveVanished(vanished).flatMap(resolution -> transaction.transactional(
                        write(run, succeeded, known, firstImport, vanished, resolution, now, today))
                    .flatMap(counts -> {
                        boolean complete = succeeded.size() == reads.size() && resolution.failure() == null;
                        return finish(withSources(run, reads)
                            .status(complete ? SyncStatus.OK : SyncStatus.PARTIAL)
                            .challenges(counts.challenges())
                            .snapshots(counts.snapshots()), firstFailure(reads, resolution.failure()));
                    }));
            });
    }

    private Mono<Boolean> firstImport(ChallengeSource source) {
        Mono<Boolean> seenBefore = source == ChallengeSource.BADGE
            ? runs.existsByBadgeStatus(SourceStatus.OK)
            : runs.existsByVirtualStatus(SourceStatus.OK);
        return seenBefore.map(seen -> !seen);
    }

    private static List<Challenge> vanished(List<SourceRead> succeeded, Collection<Challenge> known) {
        Set<String> listed = new HashSet<>();
        Set<ChallengeSource> readSources = new HashSet<>();
        for (SourceRead read : succeeded) {
            readSources.add(read.source());
            read.items().forEach(item -> listed.add(key(read.source(), item.uuid())));
        }
        return known.stream()
            .filter(c -> c.getState() == ChallengeState.ACTIVE)
            .filter(c -> readSources.contains(c.getSource()))
            .filter(c -> !listed.contains(key(c.getSource(), c.getGarminUuid())))
            .toList();
    }

    /**
     * Finds the final value of challenges gone from their joined list: in the list of ended challenges first, then
     * (badge challenges) one by one. A failed read leaves them unresolved, i.e. unchanged.
     */
    private Mono<Resolution> resolveVanished(List<Challenge> vanished) {
        if (vanished.isEmpty()) {
            return Mono.just(new Resolution(Map.of(), Map.of(), null));
        }
        Set<String> wanted = vanished.stream().map(Challenge::getGarminUuid).collect(Collectors.toSet());
        return readCompleted(wanted, 1, 1, new HashMap<>(), new HashSet<>())
            .flatMap(completed -> Flux.fromIterable(vanished)
                .filter(c -> c.getSource() == ChallengeSource.BADGE && !completed.containsKey(c.getGarminUuid()))
                .concatMap(c -> garmin.badgeChallenge(c.getGarminUuid())
                    .map(detail -> Map.entry(c.getGarminUuid(), Optional.of(detail)))
                    .onErrorResume(GarminException.class, e -> e.getFailure() == GarminFailure.NOT_FOUND
                        ? Mono.just(Map.entry(c.getGarminUuid(), Optional.<GarminChallenge>empty()))
                        : Mono.error(e)))
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .map(details -> new Resolution(completed, details, null)))
            .onErrorResume(GarminException.class, e -> {
                log.warn("Final values of {} ended challenges could not be read: {}", vanished.size(), e.getMessage());
                return Mono.just(new Resolution(Map.of(), Map.of(), e));
            });
    }

    /**
     * Pages through the ended challenges (oldest first) until every wanted one is found, a page is short, a page
     * brings nothing new, or {@code completed-max-pages} is reached. Pages advance by entries ({@code start} is
     * 1-based); whether Garmin counts entries or pages is not verified, hence the "nothing new" guard.
     */
    private Mono<Map<String, GarminChallenge>> readCompleted(
        Set<String> wanted, int start, int page, Map<String, GarminChallenge> found, Set<String> seen) {
        return garmin.completedBadgeChallenges(start).flatMap(items -> {
            boolean anythingNew = false;
            for (GarminChallenge item : items) {
                if (item.uuid() != null && seen.add(item.uuid())) {
                    anythingNew = true;
                    if (wanted.contains(item.uuid())) {
                        found.put(item.uuid(), item);
                    }
                }
            }
            if (!anythingNew && !items.isEmpty()) {
                log.warn("Page {} of the ended Garmin challenges repeated earlier entries; paging stopped", page);
            }
            boolean done = found.keySet().containsAll(wanted) || items.size() < completedPageSize || !anythingNew
                || page >= completedMaxPages;
            return done ? Mono.just(found) : readCompleted(wanted, start + completedPageSize, page + 1, found, seen);
        });
    }

    private Mono<Counts> write(SyncRun run, List<SourceRead> succeeded, Map<String, Challenge> known,
                               Map<ChallengeSource, Boolean> firstImport, List<Challenge> vanished,
                               Resolution resolution, Instant now, LocalDate today) {
        List<Mono<Integer>> steps = new ArrayList<>();
        int listed = 0;
        for (SourceRead read : succeeded) {
            Map<String, GarminChallenge> unique = new LinkedHashMap<>();
            read.items().forEach(item -> unique.putIfAbsent(item.uuid(), item));
            listed += unique.size();
            for (GarminChallenge item : unique.values()) {
                Challenge existing = known.get(key(read.source(), item.uuid()));
                steps.add(upsertListed(run, read.source(), item, existing, firstImport.get(read.source()), now, today));
            }
        }
        if (resolution.failure() == null) {
            vanished.forEach(c -> steps.add(close(run, c, resolution, now, today)));
        }
        int challengeCount = listed;
        return Flux.concat(steps).reduce(0, Integer::sum).map(written -> new Counts(challengeCount, written));
    }

    /**
     * Saves the challenge as listed and, unless it has not started yet, its snapshot. Returns snapshots written.
     */
    private Mono<Integer> upsertListed(SyncRun run, ChallengeSource source, GarminChallenge item, Challenge existing,
                                       boolean firstImport, Instant now, LocalDate today) {
        // challenges found by the first import were joined at an unknown time
        Instant joinedSeenAt = firstImport ? null : now;
        Challenge.ChallengeBuilder builder = existing != null
            ? existing.toBuilder()
            : Challenge.builder().source(source).garminUuid(item.uuid()).firstSeenAt(now).joinedSeenAt(joinedSeenAt);
        LocalDateTime earnedAt = ChallengeMapper.dateTime(item.badgeEarnedDate());
        if (earnedAt == null && existing != null) {
            earnedAt = existing.getEarnedAt();
        }
        Challenge challenge = ChallengeMapper.describe(builder, item)
            .state(ChallengeState.ACTIVE)
            .lastSeenAt(now)
            .earnedAt(earnedAt)
            .closedAt(null)
            .finalSource(null)
            .build();
        if (existing == null && challenge.getUnit() == ChallengeUnit.UNKNOWN) {
            log.warn("Challenge {} uses Garmin unit {} whose scale is not verified; raw values are shown",
                item.uuid(), item.badgeUnitId());
        }
        boolean upcoming = challenge.getStartDate() != null && today.isBefore(challenge.getStartDate());
        return challenges.save(challenge).flatMap(saved -> upcoming || item.badgeProgressValue() == null
            ? Mono.just(0)
            : snapshots.save(snapshot(run, saved, item, SnapshotSource.LIST, now, today)).thenReturn(1));
    }

    /**
     * Applies what was found about a challenge gone from its joined list. Returns snapshots written.
     */
    private Mono<Integer> close(SyncRun run, Challenge challenge, Resolution resolution, Instant now, LocalDate today) {
        GarminChallenge completed = resolution.completed().get(challenge.getGarminUuid());
        Optional<GarminChallenge> detail = resolution.details().getOrDefault(challenge.getGarminUuid(), Optional.empty());
        if (completed != null) {
            return closeWithFinal(run, challenge, completed, FinalSource.COMPLETED, SnapshotSource.COMPLETED, now, today);
        }
        if (detail.isPresent()) {
            GarminChallenge item = detail.get();
            LocalDate end = ChallengeMapper.date(item.endDate());
            if (end != null && end.isBefore(today)) {
                return closeWithFinal(run, challenge, item, FinalSource.DETAIL, SnapshotSource.DETAIL, now, today);
            }
            if (!Boolean.FALSE.equals(item.userJoined())) {
                log.warn("Challenge {} is missing from the joined list but Garmin still reports it joined and running; "
                    + "left unchanged", challenge.getGarminUuid());
                return Mono.just(0);
            }
        }
        boolean ended = (challenge.getEndDate() != null && challenge.getEndDate().isBefore(today)) || challenge.getEarnedAt() != null;
        if (ended) {
            log.warn("Final value of ended challenge {} not found at Garmin; its last reading is kept", challenge.getGarminUuid());
        }
        return challenges.save(challenge.toBuilder()
                .state(ended ? ChallengeState.ENDED : ChallengeState.LEFT)
                .closedAt(now)
                .finalSource(ended ? FinalSource.LAST_SNAPSHOT : null)
                .build())
            .thenReturn(0);
    }

    private Mono<Integer> closeWithFinal(SyncRun run, Challenge challenge, GarminChallenge item, FinalSource finalSource,
                                         SnapshotSource snapshotSource, Instant now, LocalDate today) {
        LocalDateTime earnedAt = ChallengeMapper.dateTime(item.badgeEarnedDate());
        Challenge closed = challenge.toBuilder()
            .state(ChallengeState.ENDED)
            .earnedAt(earnedAt != null ? earnedAt : challenge.getEarnedAt())
            .closedAt(now)
            .finalSource(finalSource)
            .build();
        return challenges.save(closed).flatMap(saved -> item.badgeProgressValue() == null
            ? Mono.just(0)
            : snapshots.save(snapshot(run, saved, item, snapshotSource, now, today)).thenReturn(1));
    }

    private ChallengeSnapshot snapshot(SyncRun run, Challenge challenge, GarminChallenge item, SnapshotSource source,
                                              Instant now, LocalDate today) {
        LocalDate progressDate = progressDate(challenge, today);
        return ChallengeSnapshot.builder()
            .challengeId(challenge.getId())
            .syncRunId(run.getId())
            .syncedAt(now)
            .progressDate(progressDate)
            .closesDay(dayClosing.closes(now, progressDate))
            .progress(item.badgeProgressValue())
            .earned(item.badgeEarnedDate() != null)
            .source(source)
            .build();
    }

    /**
     * The day a reading belongs to: today, but never after the challenge's end date (or, without dates, the day
     * it was earned), so a final value read the next morning closes the challenge's last day.
     */
    static LocalDate progressDate(Challenge challenge, LocalDate today) {
        if (challenge.getEndDate() != null) {
            return challenge.getEndDate().isBefore(today) ? challenge.getEndDate() : today;
        }
        if (challenge.getState() == ChallengeState.ENDED && challenge.getEarnedAt() != null
            && challenge.getEarnedAt().toLocalDate().isBefore(today)) {
            return challenge.getEarnedAt().toLocalDate();
        }
        return today;
    }

    private static SyncRun.SyncRunBuilder withSources(SyncRun run, List<SourceRead> reads) {
        SyncRun.SyncRunBuilder builder = run.toBuilder();
        for (SourceRead read : reads) {
            if (read.source() == ChallengeSource.BADGE) {
                builder.badgeStatus(read.status());
            } else {
                builder.virtualStatus(read.status());
            }
        }
        return builder;
    }

    private static GarminException firstFailure(List<SourceRead> reads, GarminException resolutionFailure) {
        return reads.stream().map(SourceRead::failure).filter(Objects::nonNull).findFirst().orElse(resolutionFailure);
    }

    private Mono<SyncRun> finish(SyncRun.SyncRunBuilder builder, GarminException failure) {
        if (failure != null) {
            builder.errorCode(failure.getFailure().name()).error(truncate(failure.getMessage()));
        }
        return finish(builder);
    }

    private Mono<SyncRun> finish(SyncRun.SyncRunBuilder builder) {
        return runs.save(builder.finishedAt(clock.instant()).build())
            .doOnNext(run -> log.info("Synchronisation {} ({}) finished: {}{}{}", run.getId(), run.getTrigger(), run.getStatus(),
                run.getChallenges() != null ? ", %d challenges, %d snapshots".formatted(run.getChallenges(), run.getSnapshots()) : "",
                run.getErrorCode() != null ? ", " + run.getErrorCode() + ": " + run.getError() : ""));
    }

    private static String key(ChallengeSource source, String uuid) {
        return source + ":" + uuid;
    }

    private static String truncate(String text) {
        return text == null || text.length() <= ERROR_LENGTH ? text : text.substring(0, ERROR_LENGTH);
    }

    private record SourceRead(ChallengeSource source, SourceStatus status, List<GarminChallenge> items, GarminException failure) {
    }

    private record Resolution(Map<String, GarminChallenge> completed, Map<String, Optional<GarminChallenge>> details,
                              GarminException failure) {
    }

    private record Counts(int challenges, int snapshots) {
    }
}
