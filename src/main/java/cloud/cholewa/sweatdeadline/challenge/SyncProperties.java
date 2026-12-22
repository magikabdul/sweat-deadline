package cloud.cholewa.sweatdeadline.challenge;

import java.time.Duration;
import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Synchronisation schedule (cron in {@code sweat-deadline.zone}, Europe/Warsaw) and its guards.
 *
 * @param schedulingEnabled  run the scheduled jobs and the start-up synchronisation; off in tests
 * @param morningCron        must finish shortly before the 07:00 report, so the report has fresh data
 * @param eveningCron        late in the evening: closes the day
 * @param tokenRefreshCron   keeps the Garmin token chain alive even without synchronisations (refreshes only when due)
 * @param onStartup          synchronise at start-up when the last successful run is older than {@code staleAfter}
 * @param minInterval        no synchronisation at start-up or on demand within this time after the previous one started
 * @param staleAfter         data older than this is reported as stale
 * @param refreshCron        ticks of the automatic refresh: how often and in which hours the watch is checked
 * @param fullInterval       a full synchronisation this long after the previous one, also without a new upload
 * @param backoffInitial     first pause of the automatic refresh after a Garmin failure, doubled each time
 * @param backoffMax         longest such pause
 * @param availableInterval  the list of challenges not joined is read at most this often (it changes a few times a month)
 * @param badgeProgressInterval the badge lists of the streaks and badges are read at most this often
 * @param rankingSettledAt   time of the day after a week from which its ranking is taken as final
 */
@ConfigurationProperties("sweat-deadline.sync")
public record SyncProperties(
    @DefaultValue("true") boolean schedulingEnabled,
    @DefaultValue("0 40 6 * * *") String morningCron,
    @DefaultValue("0 45 23 * * *") String eveningCron,
    @DefaultValue("0 15 3 * * *") String tokenRefreshCron,
    @DefaultValue("true") boolean onStartup,
    @DefaultValue("10m") Duration minInterval,
    @DefaultValue("18h") Duration staleAfter,
    @DefaultValue("30 */5 6-23 * * *") String refreshCron,
    @DefaultValue("1h") Duration fullInterval,
    @DefaultValue("15m") Duration backoffInitial,
    @DefaultValue("4h") Duration backoffMax,
    @DefaultValue("12:30") LocalTime rankingSettledAt,
    @DefaultValue("6h") Duration availableInterval,
    @DefaultValue("20h") Duration badgeProgressInterval
) {
}
