package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.AvailableChallengeService;
import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeService;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengeQueryService;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.EarnedChallenge;
import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.StringJoiner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.function.Tuple2;
import reactor.util.function.Tuple7;

/**
 * Sends each kind of e-mail at most once per day: the day and kind are claimed in the database first, so a restart or
 * a second pod does not send it again (docs/reports/morning-email.md).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /** A SENDING delivery older than this belongs to a stopped application. */
    private static final Duration ABANDONED_AFTER = Duration.ofMinutes(10);

    private final ReportDeliveryRepository deliveries;
    private final ChallengeQueryService queries;
    private final AvailableChallengeService availableChallenges;
    private final BadgeService badges;
    private final SyncService sync;
    private final ReportComposer composer;
    private final ReportRenderer renderer;
    private final ReportMailer mailer;
    private final ReportProperties properties;
    private final Clock clock;
    private final WatchWait watchWait;

    /** The latest delivery of that kind. */
    public Mono<ReportDelivery> last(ReportKind kind) {
        return deliveries.findFirstByKindOrderByReportDateDesc(kind);
    }

    /**
     * Sends today's report of that kind. Completes with the delivery as recorded, sent or failed; the work goes on
     * even when the caller goes away.
     *
     * <p>A scheduled report first waits for the watch; nothing is claimed while it waits.
     *
     * @throws ReportRejectedException when today's report is not to be sent now
     */
    public Mono<ReportDelivery> send(ReportKind kind, ReportTrigger trigger) {
        return Mono.defer(() -> detached(awaitWatch(kind, trigger)
            .flatMap(upload -> claimAndDeliver(kind, trigger, retryBefore(trigger), upload))));
    }

    private Mono<Optional<Instant>> awaitWatch(ReportKind kind, ReportTrigger trigger) {
        return trigger == ReportTrigger.SCHEDULED ? watchWait.await(kind) : Mono.just(Optional.empty());
    }

    /**
     * Tries again today's reports whose send failed, once their wait is over. Other failures (nothing configured, a
     * refused login) would only fail again.
     */
    public Flux<ReportDelivery> retryFailed() {
        return Flux.defer(() -> deliveries
            .findByReportDateAndStatusAndErrorCode(LocalDate.now(clock), DeliveryStatus.FAILED, ReportError.SEND_FAILED)
            .filter(this::retryDue)
            .concatMap(this::retry));
    }

    private boolean retryDue(ReportDelivery delivery) {
        return delivery.getAttempts() <= properties.retryDelays().size()
            && !delivery.getAttemptedAt().plus(delayAfter(delivery)).isAfter(clock.instant());
    }

    private Duration delayAfter(ReportDelivery delivery) {
        return properties.retryDelays().get(delivery.getAttempts() - 1);
    }

    private Mono<ReportDelivery> retry(ReportDelivery delivery) {
        return detached(claimAndDeliver(delivery.getKind(), ReportTrigger.RETRY,
            clock.instant().minus(delayAfter(delivery)), Optional.empty()));
    }

    private static Mono<ReportDelivery> detached(Mono<ReportDelivery> work) {
        return Mono.fromFuture(work.toFuture(), true);
    }

    /** A scheduled report follows a failed one at once, a manual one only after a pause. */
    private Instant retryBefore(ReportTrigger trigger) {
        Instant now = clock.instant();
        return trigger == ReportTrigger.MANUAL ? now.minus(properties.retryInterval()) : now;
    }

    private Mono<ReportDelivery> claimAndDeliver(ReportKind kind, ReportTrigger trigger, Instant retryBefore,
                                                 Optional<Instant> upload) {
        LocalDate today = LocalDate.now(clock);
        return deliveries.claim(today, kind.name(), trigger.name(), clock.instant(), retryBefore)
            .flatMap(claimed -> deliverOrReject(claimed, today, kind, trigger, upload));
    }

    private Mono<ReportDelivery> deliverOrReject(long claimed, LocalDate date, ReportKind kind,
                                                 ReportTrigger trigger, Optional<Instant> upload) {
        return claimed > 0 ? deliver(date, kind, trigger, upload) : rejected(date, kind);
    }

    private Mono<ReportDelivery> rejected(LocalDate date, ReportKind kind) {
        return deliveries.findByReportDateAndKind(date, kind).flatMap(this::rejection);
    }

    private Mono<ReportDelivery> rejection(ReportDelivery delivery) {
        return Mono.error(delivery.getStatus() == DeliveryStatus.FAILED
            ? ReportRejectedException.tooSoon(delivery.getAttemptedAt().plus(properties.retryInterval()))
            : ReportRejectedException.alreadySent());
    }

    private Mono<ReportDelivery> deliver(LocalDate date, ReportKind kind, ReportTrigger trigger,
                                         Optional<Instant> upload) {
        if (!mailer.configured()) {
            return failed(date, kind, ReportError.NOT_CONFIGURED, null);
        }
        return synchronise(trigger, upload)
            .then(Mono.defer(() -> compose(date, kind)))
            .flatMap(this::sendAndRecord)
            .onErrorResume(error -> failed(date, kind, ReportError.COMPOSE_FAILED, error));
    }

    /**
     * Reads Garmin again unless it was just tried and the watch has not uploaded since. A synchronisation already
     * running is waited for. Whatever goes wrong, the report is still sent and says how old its data is.
     */
    private Mono<Void> synchronise(ReportTrigger trigger, Optional<Instant> upload) {
        SyncTrigger syncTrigger = trigger == ReportTrigger.MANUAL ? SyncTrigger.MANUAL : SyncTrigger.SCHEDULED;
        return queries.syncState()
            .filter(state -> needsRead(state, upload))
            .flatMap(state -> sync.synchroniseWhenIdle(syncTrigger))
            .timeout(properties.syncTimeout())
            .then()
            .onErrorResume(ReportService::sendAnyway);
    }

    private boolean needsRead(SyncState state, Optional<Instant> upload) {
        return notJustTried(state) || upload.isPresent() && !readSince(state, upload.get());
    }

    private static boolean readSince(SyncState state, Instant upload) {
        return state.lastSuccessfulRun() != null && upload.equals(state.lastSuccessfulRun().watchUploadedAt());
    }

    private boolean notJustTried(SyncState state) {
        return state.lastRun() == null
            || state.lastRun().startedAt().plus(properties.retryInterval()).isBefore(clock.instant());
    }

    private static Mono<Void> sendAnyway(Throwable error) {
        log.warn("No synchronisation before the report: {}", types(error));
        return Mono.empty();
    }

    private Mono<Report> compose(LocalDate date, ReportKind kind) {
        return sinceLastEmail()
            .flatMap(since -> sources(kind, date, since))
            .map(sources -> compose(date, kind, sources));
    }

    /**
     * What an e-mail names as earned is what the application first saw earned after the previous e-mail went out, so
     * each one is named once, in the first e-mail that can know it. The moment is when it went out, not when it was
     * claimed: an e-mail reads Garmin after it is claimed, and what that read finds is named by that very e-mail. When
     * the previous e-mail failed, the one before it counts, so nothing is lost; before the first one, everything
     * recorded counts.
     */
    private Mono<Instant> sinceLastEmail() {
        return deliveries.findFirstByStatusOrderBySentAtDesc(DeliveryStatus.SENT)
            .map(ReportDelivery::getSentAt)
            .defaultIfEmpty(Instant.EPOCH);
    }

    private Mono<ReportSources> sources(ReportKind kind, LocalDate date, Instant since) {
        return Mono.zip(queries.day(kind.summarised(date)), queries.current(), queries.syncState(),
                queries.endedWeeks(), availableChallenges.reminders(), badges.reported(), newlyEarned(since))
            .map(ReportService::sourcesOf);
    }

    private Mono<List<String>> newlyEarned(Instant since) {
        return Mono.zip(queries.earnedSince(since), badges.earnedSince(since)).map(ReportService::titles);
    }

    private static List<String> titles(Tuple2<List<EarnedChallenge>, List<BadgeView>> earned) {
        Stream<String> challenges = earned.getT1().stream().map(ReportService::title);
        Stream<String> badges = earned.getT2().stream().map(ReportService::title);
        return Stream.concat(challenges, badges).distinct().toList();
    }

    private static String title(EarnedChallenge challenge) {
        return ChallengeTitles.title(challenge.badgeKey(), challenge.name());
    }

    private static String title(BadgeView badge) {
        return ChallengeTitles.title(badge.badgeKey(), badge.name());
    }

    private static ReportSources sourcesOf(
        Tuple7<DayChanges, List<ChallengeView>, SyncState, List<ChallengeView>, List<AvailableView>, List<BadgeView>,
            List<String>> sources) {
        return new ReportSources(sources.getT1(), sources.getT2(), sources.getT3(), sources.getT4(), sources.getT5(),
            sources.getT6(), sources.getT7());
    }

    private Report compose(LocalDate date, ReportKind kind, ReportSources sources) {
        return switch (kind) {
            case MORNING -> composer.morning(date, sources);
            case EVENING -> composer.evening(date, sources);
        };
    }

    private Mono<ReportDelivery> sendAndRecord(Report report) {
        return mailer.send(renderer.render(report))
            .then(Mono.defer(() -> sent(report)))
            .onErrorResume(MailException.class,
                error -> failed(report.date(), report.kind(), errorOf(error), error));
    }

    private Mono<ReportDelivery> sent(Report report) {
        log.info("{} report for {} sent{}", report.kind(), report.date(), report.stale() ? " with stale data" : "");
        return store(report.date(), report.kind(), DeliveryStatus.SENT, report.stale(), null);
    }

    private static ReportError errorOf(MailException error) {
        return error instanceof MailAuthenticationException ? ReportError.AUTHENTICATION : ReportError.SEND_FAILED;
    }

    private Mono<ReportDelivery> failed(LocalDate date, ReportKind kind, ReportError code, Throwable error) {
        log.error("{} report for {} not sent: {} ({})", kind, date, code, types(error));
        return store(date, kind, DeliveryStatus.FAILED, null, code);
    }

    /** The exception types down the causes; their messages are left out, as they may hold addresses. */
    private static String types(Throwable error) {
        StringJoiner types = new StringJoiner(" <- ");
        types.setEmptyValue("no exception");
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            types.add(cause.getClass().getSimpleName());
        }
        return types.toString();
    }

    private Mono<ReportDelivery> store(LocalDate date, ReportKind kind, DeliveryStatus status, Boolean stale,
                                       ReportError error) {
        return deliveries.findByReportDateAndKind(date, kind)
            .map(delivery -> finished(delivery, status, stale, error))
            .flatMap(deliveries::save);
    }

    private ReportDelivery finished(ReportDelivery delivery, DeliveryStatus status, Boolean stale, ReportError error) {
        return delivery.toBuilder()
            .status(status)
            .sentAt(status == DeliveryStatus.SENT ? clock.instant() : null)
            .stale(stale)
            .errorCode(error)
            .build();
    }

    /**
     * Marks deliveries left SENDING by a stopped application as failed. They are not sent again by themselves.
     */
    public Mono<Long> closeInterrupted() {
        return deliveries
            .findByStatusAndAttemptedAtLessThan(DeliveryStatus.SENDING, clock.instant().minus(ABANDONED_AFTER))
            .map(delivery -> finished(delivery, DeliveryStatus.FAILED, null, ReportError.INTERRUPTED))
            .flatMap(deliveries::save)
            .count();
    }
}
