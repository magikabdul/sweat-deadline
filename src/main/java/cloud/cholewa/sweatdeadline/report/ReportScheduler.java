package cloud.cholewa.sweatdeadline.report;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import reactor.core.publisher.Flux;

/**
 * The 07:00 and 21:00 reports, and the automatic attempts after a failed send.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "sweat-deadline.report.scheduling-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class ReportScheduler {

    private final ReportService reports;
    private final ReportProperties properties;

    @Scheduled(cron = "${sweat-deadline.report.cron:0 0 7 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void morningReport() {
        send(ReportKind.MORNING);
    }

    @Scheduled(cron = "${sweat-deadline.report.evening-cron:0 0 21 * * *}",
        zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void eveningReport() {
        if (!properties.eveningEnabled()) {
            return;
        }
        send(ReportKind.EVENING);
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void retryFailedReports() {
        subscribe(reports.retryFailed());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        reports.closeInterrupted()
            .subscribe(
                closed -> log.debug("{} abandoned report deliveries closed", closed),
                error -> log.warn("Abandoned report deliveries not closed: {}", error.getClass().getSimpleName()));
    }

    private void send(ReportKind kind) {
        subscribe(reports.send(kind, ReportTrigger.SCHEDULED).flux());
    }

    private static void subscribe(Flux<ReportDelivery> deliveries) {
        deliveries.subscribe(
            delivery -> log.debug("{} report: {}", delivery.getKind(), delivery.getStatus()),
            error -> log.warn("Report not sent: {}", error.getClass().getSimpleName()));
    }
}
