package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.ChallengeQueryService;
import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.StringJoiner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/**
 * Sends the morning e-mail at most once per day: the day is claimed in the database first, so a restart or a second
 * pod does not send it again (docs/reports/morning-email.md).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /** A SENDING delivery older than this belongs to a stopped application. */
    private static final Duration ABANDONED_AFTER = Duration.ofMinutes(10);

    private final ReportDeliveryRepository deliveries;
    private final ChallengeQueryService queries;
    private final SyncService sync;
    private final ReportComposer composer;
    private final ReportRenderer renderer;
    private final ReportMailer mailer;
    private final ReportProperties properties;
    private final Clock clock;

    public Mono<ReportDelivery> last() {
        return deliveries.findFirstByOrderByReportDateDesc();
    }

    /**
     * Sends today's report. Completes with the delivery as recorded, sent or failed; the work goes on even when the
     * caller goes away.
     *
     * @throws ReportRejectedException when today's report is not to be sent now
     */
    public Mono<ReportDelivery> send(ReportTrigger trigger) {
        return Mono.defer(() -> Mono.fromFuture(claimAndDeliver(trigger).toFuture(), true));
    }

    private Mono<ReportDelivery> claimAndDeliver(ReportTrigger trigger) {
        LocalDate today = LocalDate.now(clock);
        Instant now = clock.instant();
        Instant retryBefore = trigger == ReportTrigger.MANUAL ? now.minus(properties.retryInterval()) : now;
        return deliveries.claim(today, trigger.name(), now, retryBefore)
            .flatMap(claimed -> deliverOrReject(claimed, today, trigger));
    }

    private Mono<ReportDelivery> deliverOrReject(long claimed, LocalDate date, ReportTrigger trigger) {
        return claimed > 0 ? deliver(date, trigger) : rejected(date);
    }

    private Mono<ReportDelivery> rejected(LocalDate date) {
        return deliveries.findById(date).flatMap(this::rejection);
    }

    private Mono<ReportDelivery> rejection(ReportDelivery delivery) {
        return Mono.error(delivery.getStatus() == DeliveryStatus.FAILED
            ? ReportRejectedException.tooSoon(delivery.getAttemptedAt().plus(properties.retryInterval()))
            : ReportRejectedException.alreadySent());
    }

    private Mono<ReportDelivery> deliver(LocalDate date, ReportTrigger trigger) {
        if (!mailer.configured()) {
            return failed(date, ReportError.NOT_CONFIGURED, null);
        }
        return synchronise(trigger)
            .then(Mono.defer(() -> compose(date)))
            .flatMap(this::sendAndRecord)
            .onErrorResume(error -> failed(date, ReportError.COMPOSE_FAILED, error));
    }

    /**
     * Reads Garmin again unless it was just tried. Whatever goes wrong, the report is still sent and says how old
     * its data is.
     */
    private Mono<Void> synchronise(ReportTrigger trigger) {
        SyncTrigger syncTrigger = trigger == ReportTrigger.MANUAL ? SyncTrigger.MANUAL : SyncTrigger.SCHEDULED;
        return queries.syncState()
            .filter(this::notJustTried)
            .flatMap(state -> sync.synchronise(syncTrigger))
            .timeout(properties.syncTimeout())
            .then()
            .onErrorResume(ReportService::sendAnyway);
    }

    private boolean notJustTried(SyncState state) {
        return state.lastRun() == null
            || state.lastRun().startedAt().plus(properties.retryInterval()).isBefore(clock.instant());
    }

    private static Mono<Void> sendAnyway(Throwable error) {
        log.warn("No synchronisation before the report: {}", types(error));
        return Mono.empty();
    }

    private Mono<Report> compose(LocalDate date) {
        return Mono.zip(queries.day(date.minusDays(1)), queries.current(), queries.syncState())
            .map(t -> composer.compose(date, t.getT1(), t.getT2(), t.getT3()));
    }

    private Mono<ReportDelivery> sendAndRecord(Report report) {
        return mailer.send(renderer.render(report))
            .then(Mono.defer(() -> sent(report)))
            .onErrorResume(MailException.class, error -> failed(report.date(), errorOf(error), error));
    }

    private Mono<ReportDelivery> sent(Report report) {
        log.info("Report for {} sent{}", report.date(), report.stale() ? " with stale data" : "");
        return store(report.date(), DeliveryStatus.SENT, report.stale(), null);
    }

    private static ReportError errorOf(MailException error) {
        return error instanceof MailAuthenticationException ? ReportError.AUTHENTICATION : ReportError.SEND_FAILED;
    }

    private Mono<ReportDelivery> failed(LocalDate date, ReportError code, Throwable error) {
        log.error("Report for {} not sent: {} ({})", date, code, types(error));
        return store(date, DeliveryStatus.FAILED, null, code);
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

    private Mono<ReportDelivery> store(LocalDate date, DeliveryStatus status, Boolean stale, ReportError error) {
        return deliveries.findById(date)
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
