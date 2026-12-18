package cloud.cholewa.sweatdeadline.report;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Sends the report. SMTP is blocking, so it runs off the event loop.
 */
@Component
class ReportMailer {

    private final ObjectProvider<JavaMailSender> sender;
    private final ReportProperties properties;

    ReportMailer(ObjectProvider<JavaMailSender> sender, ReportProperties properties) {
        this.sender = sender;
        this.properties = properties;
    }

    boolean configured() {
        return sender.getIfAvailable() != null && properties.addressed();
    }

    Mono<Void> send(ReportMessage message) {
        return Mono.<Void>fromRunnable(() -> sendBlocking(message)).subscribeOn(Schedulers.boundedElastic());
    }

    private void sendBlocking(ReportMessage message) {
        JavaMailSender mail = sender.getObject();
        MimeMessage mime = mail.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.sender());
            helper.setTo(properties.recipient());
            helper.setSubject(message.subject());
            helper.setText(message.text(), message.html());
        } catch (MessagingException e) {
            throw new MailPreparationException(e);
        }
        mail.send(mime);
    }
}
