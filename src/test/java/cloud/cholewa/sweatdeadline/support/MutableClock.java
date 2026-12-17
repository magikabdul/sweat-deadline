package cloud.cholewa.sweatdeadline.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A clock the tests move by hand, in Europe/Warsaw.
 */
public class MutableClock extends Clock {

    public static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");

    private final AtomicReference<Instant> now;

    public MutableClock(LocalDateTime localNow) {
        this.now = new AtomicReference<>(localNow.atZone(WARSAW).toInstant());
    }

    public void set(LocalDateTime localNow) {
        now.set(localNow.atZone(WARSAW).toInstant());
    }

    @Override
    public ZoneId getZone() {
        return WARSAW;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
        return now.get();
    }
}
