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
 * <p>Only list reads count. The light watch check is not recorded in {@code sync_run}: when it fails the checks pause
 * ({@link GarminBackoff}) but the hourly full synchronisation still runs without it, so the data stays fresh and
 * only the watch's upload time is unknown. A run that ends as {@code INTERNAL} leaves the source statuses null, so an
 * error of the application itself is never reported as Garmin's.
 */
@Component
@RequiredArgsConstructor
public class GarminHealth {

    static final int FAILED_RUNS = 2;

    private final SyncRunRepository runs;

    /**
     * @param loginNeeded      the tokens are unusable and the owner has to log in
     * @param lastBadgeRead    start of the latest run that read the badge list; null when none did
     */
    public Mono<List<SourceProblem>> problems(boolean loginNeeded, Instant lastBadgeRead) {
        if (loginNeeded) {
            return Mono.just(List.of(new SourceProblem(null, GarminProblem.LOGIN, null, lastBadgeRead)));
        }
        return Flux.fromArray(GarminSource.values())
            .concatMap(this::problem)
            .collectList();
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
        }).map(SyncRun::getStartedAt);
    }

    private static SourceStatus status(GarminSource source, SyncRun run) {
        return switch (source) {
            case BADGE -> run.getBadgeStatus();
            case VIRTUAL -> run.getVirtualStatus();
            case AD_HOC -> run.getAdHocStatus();
            case AVAILABLE -> run.getAvailableStatus();
        };
    }
}
