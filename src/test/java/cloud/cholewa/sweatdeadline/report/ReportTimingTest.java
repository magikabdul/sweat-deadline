package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.support.CronExpression;

/**
 * The evening e-mail goes out late, so every attempt at it has to fall before the midnight that ends its day: a
 * retry is made only on the report's own day (docs/reports/evening-email.md).
 */
class ReportTimingTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 11);

    @Test
    void theEveningEmailAndItsLastRetryFallBeforeMidnight() throws IOException {
        ReportProperties properties = shipped();

        LocalDateTime start = CronExpression.parse(properties.eveningCron()).next(DAY.atStartOfDay());
        Duration retries = properties.retryDelays().stream().reduce(Duration.ZERO, Duration::plus);
        LocalDateTime lastAttempt = start.plus(properties.watchWait(ReportKind.EVENING)).plus(properties.syncTimeout())
            .plus(retries);

        assertThat(start).isEqualTo(DAY.atTime(23, 0));
        assertThat(lastAttempt).isBefore(DAY.plusDays(1).atStartOfDay());
    }

    @Test
    void theMorningEmailKeepsItsLongerWait() throws IOException {
        assertThat(shipped().watchWait(ReportKind.MORNING)).isEqualTo(Duration.ofMinutes(30));
    }

    /** The values the application starts with: the shipped application.yml, placeholders resolved to their defaults. */
    private static ReportProperties shipped() throws IOException {
        MutablePropertySources sources = new MutablePropertySources();
        for (PropertySource<?> source : new YamlPropertySourceLoader()
            .load("application", new ClassPathResource("application.yml"))) {
            sources.addLast(source);
        }
        Binder binder = new Binder(ConfigurationPropertySources.from(sources),
            new PropertySourcesPlaceholdersResolver(sources));
        return binder.bind("sweat-deadline.report", ReportProperties.class).get();
    }
}
