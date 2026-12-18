package cloud.cholewa.sweatdeadline.report;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The morning e-mail. Sender and recipient come from the Kubernetes Secret (docs/deployment/credentials.md).
 *
 * @param schedulingEnabled send at {@code cron}; off in tests
 * @param cron              when the report goes out, in {@code sweat-deadline.zone}
 * @param sender            address of the sending mailbox
 * @param recipient         who gets the report
 * @param appUrl            address of the UI, linked from the e-mail; blank for no link
 * @param syncTimeout       how long to wait for the synchronisation before sending with what is stored
 * @param retryInterval     how soon after a failed attempt another one may be asked for
 */
@ConfigurationProperties("sweat-deadline.report")
public record ReportProperties(
    @DefaultValue("true") boolean schedulingEnabled,
    @DefaultValue("0 0 7 * * *") String cron,
    String sender,
    String recipient,
    String appUrl,
    @DefaultValue("2m") Duration syncTimeout,
    @DefaultValue("10m") Duration retryInterval
) {

    boolean addressed() {
        return present(sender) && present(recipient);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "ReportProperties[cron=%s, addresses=<redacted>]".formatted(cron);
    }
}
