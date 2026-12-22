package cloud.cholewa.sweatdeadline.challenge;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.support.MutableClock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class DayClosingTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Test
    void aReadingClosesItsDayFromTheEveningCronOn() {
        DayClosing closing = closing("0 45 23 * * *");

        assertThat(closing.closes(at(23, 44), DAY)).isFalse();
        assertThat(closing.closes(at(23, 45), DAY)).isTrue();
        assertThat(closing.closes(at(23, 59), DAY)).isTrue();
        assertThat(closing.closingTime(DAY)).isEqualTo(DAY.atTime(23, 45));
    }

    @Test
    void anEveningRunFiredAMomentEarlyStillClosesTheDay() {
        DayClosing closing = closing("0 45 23 * * *");

        assertThat(closing.closes(at(23, 45).minusMillis(5), DAY)).isTrue();
        assertThat(closing.closes(at(23, 45).minusSeconds(31), DAY)).isFalse();
    }

    @Test
    void aFinalValueReadOnALaterDayClosesTheDayItBelongsTo() {
        DayClosing closing = closing("0 45 23 * * *");

        assertThat(closing.closes(at(6, 40).plus(Duration.ofDays(1)), DAY)).isTrue();
        assertThat(closing.closes(at(6, 40), DAY.plusDays(1))).isFalse();
    }

    @Test
    void theLastFiringOfTheDayCountsAndADayWithoutFiringNeverClosesByTime() {
        DayClosing twice = closing("0 0 20,23 * * *");
        assertThat(twice.closes(at(21, 0), DAY)).isFalse();
        assertThat(twice.closes(at(23, 0), DAY)).isTrue();

        DayClosing weekdays = closing("0 45 23 * * MON-FRI");
        LocalDate saturday = LocalDate.of(2026, 12, 12);
        assertThat(weekdays.closingTime(saturday)).isNull();
        assertThat(weekdays.closes(saturday.atTime(23, 50).atZone(MutableClock.WARSAW).toInstant(), saturday)).isFalse();
    }

    private static java.time.Instant at(int hour, int minute) {
        return DAY.atTime(hour, minute).atZone(MutableClock.WARSAW).toInstant();
    }

    private static DayClosing closing(String eveningCron) {
        SyncProperties properties = new SyncProperties(true, "0 40 6 * * *", eveningCron, "0 15 3 * * *", true,
            Duration.ofMinutes(10), Duration.ofHours(18), "30 */5 6-23 * * *", Duration.ofHours(1),
            Duration.ofMinutes(15), Duration.ofHours(4), LocalTime.of(12, 30), Duration.ofHours(6), Duration.ofHours(24));
        return new DayClosing(properties, new MutableClock(LocalDateTime.of(2026, 12, 10, 12, 0)));
    }
}
