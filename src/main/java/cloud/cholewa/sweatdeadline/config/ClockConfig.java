package cloud.cholewa.sweatdeadline.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The application's clock. Its zone ({@code sweat-deadline.zone}, Europe/Warsaw) decides which day a reading
 * belongs to.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    public Clock clock(@Value("${sweat-deadline.zone:Europe/Warsaw}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
