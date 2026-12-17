package cloud.cholewa.sweatdeadline.challenge;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

/**
 * Decides whether a reading closes its day. A day D is closed by a reading attributed to D that was taken at or
 * after the last time the evening cron fires on D (the scheduled evening run, or any later manual or start-up run
 * that day), or by a final value read on a later day and attributed back to D (an ended challenge's last day).
 * Decided when the snapshot is written, so a later change of the cron does not rewrite history.
 */
@Component
public class DayClosing {

    /** The scheduler may fire slightly early when the system clock is corrected while it waits. */
    private static final Duration EARLY_FIRING_TOLERANCE = Duration.ofSeconds(30);

    private final CronExpression evening;
    private final ZoneId zone;

    public DayClosing(SyncProperties properties, Clock clock) {
        this.evening = CronExpression.parse(properties.eveningCron());
        this.zone = clock.getZone();
    }

    public boolean closes(Instant syncedAt, LocalDate progressDate) {
        ZonedDateTime synced = syncedAt.atZone(zone);
        if (progressDate.isBefore(synced.toLocalDate())) {
            return true;
        }
        if (progressDate.isAfter(synced.toLocalDate())) {
            return false;
        }
        LocalDateTime closesAt = closingTime(progressDate);
        return closesAt != null && !synced.toLocalDateTime().isBefore(closesAt.minus(EARLY_FIRING_TOLERANCE));
    }

    /**
     * The last time the evening cron fires on {@code day}; {@code null} when it does not fire that day.
     */
    LocalDateTime closingTime(LocalDate day) {
        LocalDateTime last = null;
        LocalDateTime next = evening.next(day.atStartOfDay().minusNanos(1));
        while (next != null && next.toLocalDate().equals(day)) {
            last = next;
            next = evening.next(next);
        }
        return last;
    }
}
