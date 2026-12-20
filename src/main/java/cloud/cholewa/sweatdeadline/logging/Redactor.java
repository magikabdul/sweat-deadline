package cloud.cholewa.sweatdeadline.logging;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Masks what must not reach the logs: host addresses, e-mail addresses and tokens. Patterns catch what has a
 * recognisable shape; host names and addresses known from the environment are masked by their value.
 */
final class Redactor {

    static final String MASK = "***";

    /** Environment variables whose values are private. */
    private static final List<String> PRIVATE_VARIABLES = List.of("DATABASE_HOST", "MAIL_HOST", "MAIL_USERNAME",
        "MAIL_RECIPIENT");

    /** Shorter values would mask ordinary words. */
    private static final int SHORTEST_VALUE = 4;

    private static final List<Pattern> PATTERNS = List.of(
        // the authority of a database or mail URL
        Pattern.compile("(?<=(?:jdbc|r2dbc):postgresql://|smtps?://)[^/\\s?;]+"),
        Pattern.compile("[\\w.+-]++@[\\w-]++(?:\\.[\\w-]++)++"),
        Pattern.compile("eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+"),
        Pattern.compile("(?i)(?<=bearer )[\\w.~+/=-]+"),
        // IPv4, also inside host/address:port; not the version in "using Java 21.0.9.1"
        Pattern.compile("(?<!Java )(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])"),
        // IPv6: full, or shortened with ::
        Pattern.compile("(?<![\\w:])(?:(?:[0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}"
            + "|(?:[0-9a-fA-F]{1,4}:){1,6}:(?:[0-9a-fA-F]{1,4}(?::[0-9a-fA-F]{1,4}){0,5})?)(?![\\w:])"),
        // host names as network errors print them: name/<address> and name:port
        Pattern.compile("(?<![\\w./-])(?![\\w.-]*\\.java:)(?:[a-zA-Z0-9-]++\\.)++[a-zA-Z]{2,}(?=(?:/<unresolved>)?(?::\\d{2,5}\\b|/\\*\\*\\*))"));

    private final List<Pattern> values;

    Redactor(Map<String, String> environment) {
        this.values = PRIVATE_VARIABLES.stream()
            .map(environment::get)
            .filter(Objects::nonNull)
            .filter(value -> value.length() >= SHORTEST_VALUE)
            .map(Redactor::wholeValue)
            .toList();
    }

    /** The value on its own: a short host name must not mask a part of a longer word. */
    private static Pattern wholeValue(String value) {
        return Pattern.compile("(?<![\\w-])" + Pattern.quote(value) + "(?![\\w-])", Pattern.CASE_INSENSITIVE);
    }

    String redact(String text) {
        if (text == null) {
            return null;
        }
        return Stream.concat(values.stream(), PATTERNS.stream())
            .reduce(text, Redactor::mask, (first, second) -> second);
    }

    private static String mask(String text, Pattern pattern) {
        return pattern.matcher(text).replaceAll(MASK);
    }
}
