package cloud.cholewa.sweatdeadline.report;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The morning and evening e-mails. Sender and recipient come from the Kubernetes Secret
 * (docs/deployment/credentials.md).
 *
 * @param schedulingEnabled send and retry on schedule; off in tests
 * @param cron              when the morning report goes out, in {@code sweat-deadline.zone}
 * @param eveningEnabled    whether the evening report goes out on schedule
 * @param eveningCron       when it does, in {@code sweat-deadline.zone}
 * @param sender            address of the sending mailbox
 * @param recipient         who gets the reports
 * @param appUrl            address of the UI, linked from the e-mail; blank for no link
 * @param syncTimeout       how long to wait for the synchronisation before sending with what is stored
 * @param retryInterval     how soon after a failed attempt another one may be asked for
 * @param retryDelays       waits before the automatic attempts after a send failure, each counted from the failed
 *                          one; empty for none
 * @param watchWait          longest the scheduled morning e-mail waits for the watch to upload
 * @param eveningWatchWait   the same for the evening e-mail, shorter so that it and its retries end before midnight
 * @param watchPoll          how often it checks while waiting
 * @param morningWatchMaxAge an upload at most this old lets the morning e-mail go at once
 * @param eveningWatchMaxAge the same for the evening e-mail
 */
@ConfigurationProperties("sweat-deadline.report")
public record ReportProperties(
    @DefaultValue("true") boolean schedulingEnabled,
    @DefaultValue("0 0 7 * * *") String cron,
    @DefaultValue("true") boolean eveningEnabled,
    @DefaultValue("0 0 23 * * *") String eveningCron,
    String sender,
    String recipient,
    String appUrl,
    @DefaultValue("2m") Duration syncTimeout,
    @DefaultValue("10m") Duration retryInterval,
    @DefaultValue({"10m", "20m"}) List<Duration> retryDelays,
    @DefaultValue("30m") Duration watchWait,
    @DefaultValue("15m") Duration eveningWatchWait,
    @DefaultValue("5m") Duration watchPoll,
    @DefaultValue("9h") Duration morningWatchMaxAge,
    @DefaultValue("2h") Duration eveningWatchMaxAge
) {

    Duration watchMaxAge(ReportKind kind) {
        return switch (kind) {
            case MORNING -> morningWatchMaxAge;
            case EVENING -> eveningWatchMaxAge;
        };
    }

    Duration watchWait(ReportKind kind) {
        return switch (kind) {
            case MORNING -> watchWait;
            case EVENING -> eveningWatchWait;
        };
    }

    boolean addressed() {
        return present(sender) && present(recipient);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "ReportProperties[cron=%s, eveningEnabled=%s, eveningCron=%s, addresses=<redacted>]"
            .formatted(cron, eveningEnabled, eveningCron);
    }
}
