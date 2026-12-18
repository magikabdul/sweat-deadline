package cloud.cholewa.sweatdeadline.report;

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
import java.time.Instant;
import java.time.LocalDateTime;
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

    private static final GreenMail SMTP = new GreenMail(new ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_SMTP));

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
    void sendsYesterdaysProgressAndTodaysPlanOnceADay() throws Exception {
        ReportDelivery delivery = reports.send(ReportTrigger.SCHEDULED).block();

        assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(delivery.getStale()).isFalse();
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
        MimeMessage message = SMTP.getReceivedMessages()[0];
        assertThat(message.getSubject()).isEqualTo("Sweat Deadline · 11 grudnia: do nadrobienia: 2");
        assertThat(message.getRecipients(Message.RecipientType.TO)[0]).hasToString(RECIPIENT);
        assertThat(message.getFrom()[0]).hasToString(SENDER);
        // the 06:40-like synchronisation of the report read the same totals, so yesterday is closed and complete
        assertThat(text(message)).contains("WCZORAJ, 10 grudnia", "Miesiąc kroków", "Bieg na 50 mil: dziś");

        Mono<ReportDelivery> again = reports.send(ReportTrigger.SCHEDULED);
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

        ReportDelivery delivery = reports.send(ReportTrigger.SCHEDULED).block();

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
        assertThat(output.getOut()).contains("Report for 2026-12-11 not sent: AUTHENTICATION")
            .doesNotContain(SENDER, RECIPIENT, PASSWORD);
        client.post().uri("/api/report").exchange()
            .expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
            .expectHeader().exists(HttpHeaders.RETRY_AFTER);

        SMTP.setUser(SENDER, SENDER, PASSWORD);
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 7, 15));

        assertThat(reports.send(ReportTrigger.MANUAL).block().getStatus()).isEqualTo(DeliveryStatus.SENT);
        assertThat(SMTP.getReceivedMessages()).hasSize(1);
    }

    @Test
    void closesADeliveryLeftSendingByAStoppedApplication() {
        client.get().uri("/api/report").exchange().expectStatus().isNotFound();
        deliveries.claim(CLOCK.instant().atZone(CLOCK.getZone()).toLocalDate(), "SCHEDULED", CLOCK.instant(),
            CLOCK.instant()).block();

        assertThat(reports.closeInterrupted().block()).isZero();
        CLOCK.set(LocalDateTime.of(2026, 12, 11, 7, 30));
        assertThat(reports.closeInterrupted().block()).isEqualTo(1);

        assertThat(reports.last().block().getErrorCode()).isEqualTo(ReportError.INTERRUPTED);
        assertThat(SMTP.getReceivedMessages()).isEmpty();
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
