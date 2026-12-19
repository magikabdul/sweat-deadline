package cloud.cholewa.sweatdeadline.logging;

import ch.qos.logback.classic.spi.IThrowableProxy;
import org.springframework.boot.logging.logback.ExtendedWhitespaceThrowableProxyConverter;

/** {@code %wEx} of the log pattern: stack traces and their messages with private data masked. */
public class RedactingThrowableConverter extends ExtendedWhitespaceThrowableProxyConverter {

    private final Redactor redactor = new Redactor(System.getenv());

    @Override
    protected String throwableProxyToString(IThrowableProxy proxy) {
        return redactor.redact(super.throwableProxyToString(proxy));
    }
}
