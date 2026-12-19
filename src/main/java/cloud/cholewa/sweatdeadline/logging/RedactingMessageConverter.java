package cloud.cholewa.sweatdeadline.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/** {@code %m} of the log pattern, with private data masked (logback-spring.xml). */
public class RedactingMessageConverter extends ClassicConverter {

    private final Redactor redactor = new Redactor(System.getenv());

    @Override
    public String convert(ILoggingEvent event) {
        return redactor.redact(event.getFormattedMessage());
    }
}
