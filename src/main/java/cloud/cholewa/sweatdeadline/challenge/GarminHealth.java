package cloud.cholewa.sweatdeadline.challenge;

import cloud.cholewa.sweatdeadline.garmin.GarminFailure;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Which Garmin sources stopped working, computed from the recorded runs (docs/domain/challenges.md, "Garmin health").
 *
 * <p>A source has a problem when its {@value #FAILED_RUNS} latest attempts both failed; a skipped read is no attempt.
 * One good read ends it. A needed login is a problem at once, for the whole access, and replaces the per-source ones.
 *
 * <p>The light watch check is not recorded in {@code sync_run}; {@link WatchCheckHealth} counts its failures in
 * memory and, once {@value WatchCheckHealth#FAILED_CHECKS} checks in a row failed, it adds the {@code WATCH} problem,
 * but only while every list reads well: a failing list (a needed login included) already says the data does not
 * refresh, and a failing token refresh fails the check too. The data stays fresh without the check, only
 * the refresh after an upload is lost. A run that ends as {@code INTERNAL} leaves the source statuses null, so an
 * error of the application itself is never reported as Garmin's.
 */
@Component
@RequiredArgsConstructor
public class GarminHealth {

    static final int FAILED_RUNS = 2;

    private final SyncRunRepository runs;
    private final WatchCheckHealth watch;

    /**
     * @param loginNeeded      the tokens are unusable and the owner has to log in
     * @param lastBadgeRead    start of the latest run that read the badge list; null when none did
     */
    public Mono<List<SourceProblem>> problems(boolean loginNeeded, Instant lastBadgeRead) {
        if (loginNeeded) {
            return Mono.just(List.of(new SourceProblem(null, GarminProblem.LOGIN, null, lastBadgeRead)));
        }
        return Flux.fromArray(GarminSource.values())
            .filter(GarminSource::isList)
            .concatMap(this::problem)
            .collectList()
            .flatMap(this::withWatch);
    }

    private Mono<List<SourceProblem>> withWatch(List<SourceProblem> lists) {
        return watch.failure()
            .filter(failure -> lists.isEmpty())
            .map(this::watchProblem)
            .orElseGet(() -> Mono.just(lists));
    }

    /** The last good check is the latest run that knew the upload time. */
    private Mono<List<SourceProblem>> watchProblem(GarminFailure failure) {
        return runs.findFirstByWatchUploadedAtNotNullOrderByStartedAtDesc()
            .map(SyncRun::getStartedAt)
            .map(Optional::of)
            .defaultIfEmpty(Optional.empty())
            .map(read -> watchProblem(failure, read.orElse(null)));
    }

    private static List<SourceProblem> watchProblem(GarminFailure failure, Instant lastGoodRead) {
        return List.of(new SourceProblem(GarminSource.WATCH, failure.problem(), failure.name(), lastGoodRead));
    }

    private Mono<SourceProblem> problem(GarminSource source) {
        return attempts(source)
            .filter(GarminHealth::failedTwice)
            .flatMap(attempts -> withLastRead(source, attempts));
    }

    private Mono<SourceProblem> withLastRead(GarminSource source, List<SyncRun> attempts) {
        return lastGoodRead(source)
            .map(Optional::of)
            .defaultIfEmpty(Optional.empty())
            .map(read -> problem(source, attempts.getFirst(), read.orElse(null)));
    }

    private static boolean failedTwice(List<SyncRun> attempts) {
        return attempts.size() == FAILED_RUNS;
    }

    private static SourceProblem problem(GarminSource source, SyncRun latest, Instant lastGoodRead) {
        GarminFailure failure = failure(source, latest);
        return new SourceProblem(source, failure.problem(), failure.name(), lastGoodRead);
    }

    /** The source's own code; runs before it was stored only have the run's, and failing that Garmin was not available. */
    private static GarminFailure failure(GarminSource source, SyncRun run) {
        String own = switch (source) {
            case BADGE -> run.getBadgeErrorCode();
            case VIRTUAL -> run.getVirtualErrorCode();
            case AD_HOC -> run.getAdHocErrorCode();
            case AVAILABLE -> run.getAvailableErrorCode();
            case BADGE_PROGRESS -> run.getBadgeProgressErrorCode();
            case WATCH -> throw notAList(source);
        };
        return GarminFailure.parse(own)
            .or(() -> GarminFailure.parse(run.getErrorCode()))
            .orElse(GarminFailure.UNAVAILABLE);
    }

    /** The two latest attempts of the source, but only while every one of them failed. */
    private Mono<List<SyncRun>> attempts(GarminSource source) {
        Flux<SyncRun> latest = switch (source) {
            case BADGE -> runs.findFirst2ByBadgeStatusNotOrderByStartedAtDesc(SourceStatus.SKIPPED);
            case VIRTUAL -> runs.findFirst2ByVirtualStatusNotOrderByStartedAtDesc(SourceStatus.SKIPPED);
            case AD_HOC -> runs.findFirst2ByAdHocStatusNotOrderByStartedAtDesc(SourceStatus.SKIPPED);
            case AVAILABLE -> runs.findFirst2ByAvailableStatusNotOrderByStartedAtDesc(SourceStatus.SKIPPED);
            case BADGE_PROGRESS -> runs.findFirst2ByBadgeProgressStatusNotOrderByStartedAtDesc(SourceStatus.SKIPPED);
            case WATCH -> throw notAList(source);
        };
        return latest.collectList().map(list -> failures(source, list));
    }

    private static List<SyncRun> failures(GarminSource source, List<SyncRun> attempts) {
        boolean allFailed = attempts.stream().allMatch(run -> failed(source, run));
        return allFailed ? attempts : List.of();
    }

    private static boolean failed(GarminSource source, SyncRun run) {
        return status(source, run) == SourceStatus.FAILED;
    }

    private Mono<Instant> lastGoodRead(GarminSource source) {
        return (switch (source) {
            case BADGE -> runs.findFirstByBadgeStatusOrderByStartedAtDesc(SourceStatus.OK);
            case VIRTUAL -> runs.findFirstByVirtualStatusOrderByStartedAtDesc(SourceStatus.OK);
            case AD_HOC -> runs.findFirstByAdHocStatusOrderByStartedAtDesc(SourceStatus.OK);
            case AVAILABLE -> runs.findFirstByAvailableStatusOrderByStartedAtDesc(SourceStatus.OK);
            case BADGE_PROGRESS -> runs.findFirstByBadgeProgressStatusOrderByStartedAtDesc(SourceStatus.OK);
            case WATCH -> throw notAList(source);
        }).map(SyncRun::getStartedAt);
    }

    private static SourceStatus status(GarminSource source, SyncRun run) {
        return switch (source) {
            case BADGE -> run.getBadgeStatus();
            case VIRTUAL -> run.getVirtualStatus();
            case AD_HOC -> run.getAdHocStatus();
            case AVAILABLE -> run.getAvailableStatus();
            case BADGE_PROGRESS -> run.getBadgeProgressStatus();
            case WATCH -> throw notAList(source);
        };
    }

    private static IllegalArgumentException notAList(GarminSource source) {
        return new IllegalArgumentException(source + " is not a list read by a run");
    }
}
