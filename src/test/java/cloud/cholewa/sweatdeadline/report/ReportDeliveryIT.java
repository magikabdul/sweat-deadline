package cloud.cholewa.sweatdeadline.report;

import static cloud.cholewa.sweatdeadline.support.GarminSamples.LAST_USED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.lastUsed;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.NON_COMPLETED;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.TOKEN;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.VIRTUAL;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.list;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.run;
import static cloud.cholewa.sweatdeadline.support.GarminSamples.steps;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cloud.cholewa.sweatdeadline.challenge.SyncService;
import cloud.cholewa.sweatdeadline.challenge.SyncTrigger;
import cloud.cholewa.sweatdeadline.support.GarminSamples;
import cloud.cholewa.sweatdeadline.support.IntegrationTest;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetup;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

/** The report against a fake SMTP server (GreenMail): content, once per day, failures. */
@ExtendWith(OutputCaptureExtension.class)
class ReportDeliveryIT extends IntegrationTest {

    private static final String SENDER = "sender@example.test";
    private static final String RECIPIENT = "recipient@example.test";
    private static final String PASSWORD = "test-password";

    /** A fixed free port, so that the server can be stopped and started again under the same address. */
    private static final GreenMail SMTP =
        new GreenMail(new ServerSetup(freePort(), "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

    static {
        SMTP.start();
    }

    @Autowired
    private WebTestClient client;
    @Autowired
    private ReportService reports;
    @Autowired
    private ReportDeliveryRepository deliveries;
    @Autowired
    private SyncService sync;

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> "127.0.0.1");
        registry.add("spring.mail.port", () -> SMTP.getSmtp().getPort());
        registry.add("spring.mail.protocol", () -> "smtp");
        registry.add("spring.mail.username", () -> SENDER);
        registry.add("spring.mail.password", () -> PASSWORD);
        registry.add("spring.mail.properties[mail.smtp.auth]", () -> "true");
        registry.add("sweat-deadline.report.sender", () -> SENDER);
        registry.add("sweat-deadline.report.recipient", () -> RECIPIENT);
        // real timers, so the wait for the watch is short here
        registry.add("sweat-deadline.report.watch-wait", () -> "PT1S");
        registry.add("sweat-deadline.report.watch-poll", () -> "PT0.05S");
    }

    @AfterAll
    static void stopSmtp() {
        SMTP.stop();
    }

    @BeforeEach
    void oneDayOfData() throws Exception {
        SMTP.purgeEmailFromAllMailboxes();
        SMTP.setUser(SENDER, SENDER, PASSWORD);
        GARMIN.respond(TOKEN, 200, GarminSamples.tokenResponse(
            GarminSamples.jwt(Instant.parse("2026-12-12T05:00:00Z"), "access"), "cmVmcmVzaA=="));
        GARMIN.respond(VIRTUAL, 200, list());
        GARMIN.respond(NON_COMPLETED, 200, list(steps("75000.0", null), run("1000.0", null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 10, 23, 45));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("90000.0", null), run("3000.0", null)));
        sync.synchronise(SyncTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 7, 0));
    }

    @Test
    void sendsWhatDeservesAttentionTodayOnceADay() throws Exception {
        ReportDelivery delivery = reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery.getStale()).isFalse();
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        MimeMessage message = SMTP.getReceivedMessages()[0];
        assertThat(message.getSubject()).isEqualTo("Sweat Deadline · 11 grudnia: do uratowania: 2");
        assertThat(message.getRecipients(Message.RecipientType.TO)[0]).hasToString(RECIPIENT);
        assertThat(message.getFrom()[0]).hasToString(SENDER);
        assertThat(text(message)).contains("DO URATOWANIA DZIŚ", "Bieg na 50 mil: dziś").doesNotContain("WCZORAJ");

        Mono<ReportDelivery> again = reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED);
        assertThatThrownBy(again::block)
            .isInstanceOf(ReportRejectedException.class);
        client.post().uri("/api/report").exchange().expectStatus().isEqualTo(HttpStatus.CONFLICT);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        client.get().uri("/api/report").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.reportDate").isEqualTo("2026-12-11")
            .jsonPath("$.status").isEqualTo("SENT")
            .jsonPath("$.sentAt").isNotEmpty();
    }

    @Test
    void isSentWithAWarningWhenGarminCannotBeRead() throws Exception {
        GARMIN.respond(NON_COMPLETED, 500, "{}");

        ReportDelivery delivery = reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery.getStale()).isTrue();
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        assertThat(SMTP.getReceivedMessages()[0].getSubject()).contains("nieaktualne dane");
        assertThat(text(SMTP.getReceivedMessages()[0])).contains("Nie udało się dziś pobrać danych z Garmina");
    }

    @Test
    void recordsAFailedSendAndAllowsAnotherAttemptLater(CapturedOutput output) {
        SMTP.setUser(SENDER, SENDER, "another-password");

        client.post().uri("/api/report").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.status").isEqualTo("FAILED")
            .jsonPath("$.errorCode").isEqualTo("AUTHENTICATION");
        assertThat(SMTP.getReceivedMessages()).isEmpty();
        assertThat(output.getOut()).contains("MORNING report for 2026-12-11 not sent: AUTHENTICATION")
            .doesNotContain(SENDER, RECIPIENT, PASSWORD);
        client.post().uri("/api/report").exchange()
            .expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
            .expectHeader().exists(HttpHeaders.RETRY_AFTER);

        SMTP.setUser(SENDER, SENDER, PASSWORD);
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 7, 15));

        assertThat(reports.send(ReportKind.MORNING, ReportTrigger.MANUAL).block().getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    @Test
    void closesADeliveryLeftSendingByAStoppedApplication() {
        client.get().uri("/api/report").exchange().expectStatus().isNotFound();
        deliveries.claim(CLOCK.instant().atZone(CLOCK.getZone()).toLocalDate(), "MORNING", "SCHEDULED",
            CLOCK.instant(), CLOCK.instant()).block();

        assertThat(reports.closeInterrupted().block()).isZero();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 7, 30));
        assertThat(reports.closeInterrupted().block()).isEqualTo(1);

        assertThat(reports.last(ReportKind.MORNING).block().getErrorCode()).isEqualTo(ReportError.INTERRUPTED);
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void sendsTheEveningReportOnceADayBesideTheMorningOne() throws Exception {
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null), run("3000.0", null)));

        ReportDelivery delivery = reports.send(ReportKind.EVENING, ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery.getStale()).isFalse();
        assertThat(SMTP.getReceivedMessages()).hasSize(2);
        MimeMessage message = SMTP.getReceivedMessages()[1];
        assertThat(message.getSubject()).startsWith("Sweat Deadline · 11 grudnia wieczorem: ruch w");
        assertThat(text(message)).contains("POSTĘP DZIŚ", "+9", "Stan na 23:00").doesNotContain("ZAGROŻONE");
        client.post().uri("/api/report?kind=EVENING").exchange().expectStatus().isEqualTo(HttpStatus.CONFLICT);
        client.get().uri("/api/report").exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.kind").isEqualTo("MORNING")
            .jsonPath("$.status").isEqualTo("SENT")
            .jsonPath("$.id").doesNotExist()
            .jsonPath("$.evening.kind").isEqualTo("EVENING")
            .jsonPath("$.evening.status").isEqualTo("SENT")
            .jsonPath("$.evening.attempts").isEqualTo(1);
    }

    @Test
    void namesEachEarnedBadgeOnceInTheFirstEmailThatCanKnowIt() throws Exception {
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        // the challenge was reached at 09:00 and a followed badge a day ago, both only learned about at noon
        earnedChallenge("Noon Run", LocalDateTime.of(2026, 12, 11, 9, 0), warsaw(12, 0, 11));
        earnedBadge(1, "Late Streak", LocalDate.of(2026, 12, 10), warsaw(12, 0, 11));
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null), run("3000.0", null)));

        reports.send(ReportKind.EVENING, ReportTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 12, 7, 0));
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(text(SMTP.getReceivedMessages()[1])).contains("ZDOBYTE OD RANA", "Noon Run", "Late Streak");
        assertThat(text(SMTP.getReceivedMessages()[2])).doesNotContain("Noon Run", "Late Streak");
    }

    @Test
    void aBadgeReachedBeforeTheEveningEmailButSeenAfterItIsInTheMorning() throws Exception {
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null), run("3000.0", null)));
        reports.send(ReportKind.EVENING, ReportTrigger.SCHEDULED).block();
        // reached at 22:30, uploaded by the watch at 23:40
        earnedChallenge("Late Upload", LocalDateTime.of(2026, 12, 11, 22, 30), warsaw(23, 40, 11));

        CLOCK.set(LocalDateTime.of(2026, 12, 12, 7, 0));
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(text(SMTP.getReceivedMessages()[1])).doesNotContain("Late Upload");
        assertThat(text(SMTP.getReceivedMessages()[2])).contains("ZDOBYTE OD WIECZORNEGO E-MAILA", "Late Upload");
    }

    @Test
    void whatTheEmailsOwnSynchronisationFindsIsNamedByThatEmailOnly() throws Exception {
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));
        // the e-mail is claimed at 23:00:00, Garmin is read half a minute later and has the goal just reached
        GARMIN.onRequest(NON_COMPLETED, () -> CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0, 30)));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("301000.0", "2026-12-11T22:55:00.0"), run("3000.0", null)));

        reports.send(ReportKind.EVENING, ReportTrigger.SCHEDULED).block();
        GARMIN.reset();
        CLOCK.set(LocalDateTime.of(2026, 12, 12, 7, 0));
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(text(SMTP.getReceivedMessages()[1])).contains("ZDOBYTE OD RANA", "Miesiąc kroków");
        assertThat(text(SMTP.getReceivedMessages()[2])).doesNotContain("Miesiąc kroków");
    }

    @Test
    void nothingIsLostWhenThePreviousEmailFailed() throws Exception {
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        earnedChallenge("Noon Run", LocalDateTime.of(2026, 12, 11, 9, 0), warsaw(12, 0, 11));
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("99000.0", null), run("3000.0", null)));
        SMTP.setUser(SENDER, SENDER, "another-password");
        assertThat(reports.send(ReportKind.EVENING, ReportTrigger.SCHEDULED).block().getStatus())
            .isEqualTo(DeliveryStatus.FAILED);

        SMTP.setUser(SENDER, SENDER, PASSWORD);
        CLOCK.set(LocalDateTime.of(2026, 12, 12, 7, 0));
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(SMTP.getReceivedMessages()).hasSize(2);
        assertThat(text(SMTP.getReceivedMessages()[1])).contains("Noon Run");
    }

    private static Instant warsaw(int hour, int minute, int day) {
        return LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.of("Europe/Warsaw")).toInstant();
    }

    private void earnedChallenge(String name, LocalDateTime earned, Instant seen) {
        db.sql("""
                INSERT INTO challenge (source, garmin_uuid, name, badge_key, kind, unit, state, first_seen_at,
                                       last_seen_at, earned_at, earned_seen_at)
                VALUES ('BADGE', :name, :name, :name, 'CUMULATIVE', 'STEPS', 'ENDED', :seen, :seen, :earned, :seen)
                """)
            .bind("name", name).bind("seen", seen).bind("earned", earned)
            .fetch().rowsUpdated().block();
    }

    private void earnedBadge(long id, String name, LocalDate earned, Instant seen) {
        db.sql("""
                INSERT INTO badge (garmin_badge_id, badge_key, name, unit, target, repeatable, earned_number,
                                   earned_date, listed, first_seen_at, last_seen_at, tracked_at, earned_seen_at)
                VALUES (:id, :name, :name, 'DAYS', 30, true, 1, :earned, true, :seen, :seen, :seen, :seen)
                """)
            .bind("id", id).bind("name", name).bind("earned", earned).bind("seen", seen)
            .fetch().rowsUpdated().block();
    }

    @Test
    void sendsTheEveningReportOnScheduleOnlyWhenItIsSwitchedOn() {
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 23, 0));

        new ReportScheduler(reports, properties(false)).eveningReport();

        client.get().uri("/api/report").exchange().expectStatus().isNotFound();

        new ReportScheduler(reports, properties(true)).eveningReport();

        assertThat(SMTP.waitForIncomingEmail(10_000, 1)).isTrue();
    }

    @Test
    void retriesAFailedSendTwiceAndThenGivesUp() {
        SMTP.stop();
        try {
            assertThat(reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block().getErrorCode())
                .isEqualTo(ReportError.SEND_FAILED);
            assertThat(retriedAt(7, 9)).isEmpty();
            assertThat(retriedAt(7, 10)).extracting(ReportDelivery::getAttempts).containsExactly(2);
            assertThat(retriedAt(7, 29)).isEmpty();
            assertThat(retriedAt(7, 30)).extracting(ReportDelivery::getTrigger).containsExactly(ReportTrigger.RETRY);
            assertThat(retriedAt(9, 0)).isEmpty();
        } finally {
            SMTP.start();
        }
    }

    @Test
    void sendsOnARetryOnceTheMailServerIsBack() {
        SMTP.stop();
        try {
            reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();
        } finally {
            SMTP.start();
            SMTP.setUser(SENDER, SENDER, PASSWORD);
        }

        assertThat(retriedAt(7, 10)).extracting(ReportDelivery::getStatus).containsExactly(DeliveryStatus.SENT);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    @Test
    void doesNotRetryARefusedLogin() {
        SMTP.setUser(SENDER, SENDER, "another-password");
        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(retriedAt(7, 30)).isEmpty();
    }

    @Test
    void aScheduledReportWaitsForTheWatchToUpload() throws Exception {
        Instant yesterdayEvening = Instant.parse("2026-12-10T15:00:00Z");
        Instant thisMorning = Instant.parse("2026-12-11T05:55:00Z");
        GARMIN.enqueue(LAST_USED, 200, lastUsed(yesterdayEvening));
        GARMIN.enqueue(LAST_USED, 200, lastUsed(yesterdayEvening));
        GARMIN.respond(LAST_USED, 200, lastUsed(thisMorning));
        GARMIN.respond(NON_COMPLETED, 200, list(steps("95000.0", null), run("3000.0", null)));

        reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(GARMIN.requests(LAST_USED)).hasSizeGreaterThanOrEqualTo(3);
        assertThat(text(SMTP.getReceivedMessages()[0]))
            .contains("Dane z zegarka z 06:55")
            .doesNotContain("Zegarek nie wysłał");
    }

    @Test
    void aScheduledReportGoesOutWithANoteWhenTheWatchStaysSilent() throws Exception {
        GARMIN.respond(LAST_USED, 200, lastUsed(Instant.parse("2026-12-10T15:00:00Z")));

        ReportDelivery delivery = reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(GARMIN.requests(LAST_USED)).hasSizeGreaterThan(5);
        assertThat(text(SMTP.getReceivedMessages()[0]))
            .contains("Dane z zegarka z 10 gru, 16:00", "Zegarek nie wysłał nowych danych od 10 gru, 16:00");
    }

    @Test
    void aScheduledReportDoesNotWaitWhileTheWatchCheckFails() {
        GARMIN.respond(LAST_USED, 500, "{}");

        ReportDelivery delivery = reports.send(ReportKind.MORNING, ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        // the failed check pauses the checks, so the wait ends at once instead of polling for 30 minutes
        assertThat(GARMIN.requests(LAST_USED)).hasSizeLessThanOrEqualTo(3);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    @Test
    void aManualReportDoesNotWaitForTheWatch() {
        GARMIN.respond(LAST_USED, 200, lastUsed(Instant.parse("2026-12-10T15:00:00Z")));

        reports.send(ReportKind.MORNING, ReportTrigger.MANUAL).block();

        // only the synchronisation before the report asks
        assertThat(GARMIN.requests(LAST_USED)).hasSizeLessThanOrEqualTo(3);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    private List<ReportDelivery> retriedAt(int hour, int minute) {
        CLOCK.set(LocalDateTime.of(2026, 12, 11, hour, minute));
        return reports.retryFailed().collectList().block();
    }

    private static ReportProperties properties(boolean eveningEnabled) {
        return new ReportProperties(false, "0 0 7 * * *", eveningEnabled, "0 0 23 * * *", SENDER, RECIPIENT, null,
            Duration.ofSeconds(5), Duration.ofMinutes(10), List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5),
            Duration.ofMillis(100),
            Duration.ofHours(9), Duration.ofHours(2));
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The plain text part, decoded. */
    private static String text(MimeMessage message) throws MessagingException, IOException {
        return plain(message.getContent()).replace("\r", "");
    }

    private static String plain(Object content) throws MessagingException, IOException {
        return switch (content) {
            case Multipart parts -> plain(parts.getBodyPart(0).getContent());
            default -> content.toString();
        };
    }
}
