package cloud.cholewa.sweatdeadline.report;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * The 07:00 report.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "sweat-deadline.report.scheduling-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class ReportScheduler {

    private final ReportService reports;

    @Scheduled(cron = "${sweat-deadline.report.cron:0 0 7 * * *}", zone = "${sweat-deadline.zone:Europe/Warsaw}")
    public void morningReport() {
        reports.send(ReportTrigger.SCHEDULED)
            .subscribe(
                delivery -> log.debug("Scheduled report: {}", delivery.getStatus()),
                error -> log.warn("Scheduled report not sent: {}", error.getClass().getSimpleName()));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        reports.closeInterrupted()
            .subscribe(
                closed -> log.debug("{} abandoned report deliveries closed", closed),
                error -> log.warn("Abandoned report deliveries not closed: {}", error.getClass().getSimpleName()));
    }
}
