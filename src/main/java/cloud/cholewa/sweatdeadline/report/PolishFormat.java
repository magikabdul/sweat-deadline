package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.ChallengeUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Amounts and dates as the Polish UI writes them (frontend/src/format/units.ts and time.ts).
 */
final class PolishFormat {

    private static final Locale POLISH = Locale.of("pl", "PL");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM", POLISH);
    private static final DateTimeFormatter WEEKDAY_DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", POLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM, HH:mm", POLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", POLISH);
    private static final String OUT_OF = " z ";
    private static final String TWO_DECIMALS = "#,##0.##";
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);
    private static final BigDecimal FRACTION_LIMIT = BigDecimal.TEN;
    private static final long SECONDS_IN_MINUTE = 60;
    private static final long SECONDS_IN_HOUR = 3600;

    private PolishFormat() {
    }

    static String day(LocalDate date) {
        return DAY.format(date);
    }

    static String weekdayDay(LocalDate date) {
        return WEEKDAY_DAY.format(date);
    }

    static String dateTime(Instant instant, ZoneId zone) {
        return DATE_TIME.format(instant.atZone(zone));
    }

    static String time(Instant instant, ZoneId zone) {
        return TIME.format(instant.atZone(zone));
    }

    /** A value in the challenge's base unit, with its unit, without a sign. */
    static String amount(BigDecimal value, ChallengeUnit unit) {
        BigDecimal size = value.abs();
        return switch (unit) {
            case DISTANCE_M -> kilometres(size);
            case SWIM_M -> swim(size);
            case ELEVATION_M -> whole(size) + " m";
            case SECONDS -> duration(size);
            case ACTIVE_CALORIES -> whole(size) + " kcal";
            case STEPS -> counted(size, "krok", "kroki", "kroków");
            case ACTIVITIES -> counted(size, "aktywność", "aktywności", "aktywności");
            case DAYS -> counted(size, "dzień", "dni", "dni");
            case LIKES -> counted(size, "polubienie", "polubienia", "polubień");
            case COUNT, NONE -> count(size);
            case UNKNOWN -> number(size, TWO_DECIMALS) + " (jednostka nieznana)";
        };
    }

    /**
     * "9 z 30 dni": a progress towards a target, the unit said once when both end in the same word. Otherwise each
     * keeps its own ("1 dzień z 30 dni", "2 h 30 min z 10 h"); an unknown unit is noted once, after the target.
     */
    static String progress(BigDecimal done, BigDecimal target, ChallengeUnit unit) {
        String targetText = amount(target, unit);
        if (unit == ChallengeUnit.UNKNOWN) {
            return number(done.abs(), TWO_DECIMALS) + OUT_OF + targetText;
        }
        return withoutSharedWord(amount(done, unit), targetText) + OUT_OF + targetText;
    }

    private static String withoutSharedWord(String done, String target) {
        int space = target.lastIndexOf(' ');
        if (space < 0) {
            return done;
        }
        String word = target.substring(space);
        return done.endsWith(word) ? done.substring(0, done.length() - word.length()) : done;
    }

    static String signed(BigDecimal value, ChallengeUnit unit) {
        String sign = switch (value.signum()) {
            case 1 -> "+";
            case -1 -> "−";
            default -> "";
        };
        return sign + amount(value, unit);
    }

    static String days(long count) {
        return counted(BigDecimal.valueOf(count), "dzień", "dni", "dni");
    }

    /** A whole count with its noun in the right form: "1 odznaka", "2 odznaki", "5 odznak". */
    static String counted(long count, String one, String few, String many) {
        return counted(BigDecimal.valueOf(count), one, few, many);
    }

    private static String kilometres(BigDecimal metres) {
        return number(metres.divide(THOUSAND), "#,##0.#") + " km";
    }

    private static String swim(BigDecimal metres) {
        return metres.compareTo(THOUSAND) >= 0 ? kilometres(metres) : whole(metres) + " m";
    }

    private static String duration(BigDecimal value) {
        long total = value.setScale(0, RoundingMode.HALF_UP).longValue();
        long hours = total / SECONDS_IN_HOUR;
        long minutes = total % SECONDS_IN_HOUR / SECONDS_IN_MINUTE;
        long seconds = total % SECONDS_IN_MINUTE;
        if (hours > 0) {
            return minutes > 0 ? "%d h %d min".formatted(hours, minutes) : "%d h".formatted(hours);
        }
        if (minutes > 0) {
            return seconds > 0 && minutes < 10 ? "%d min %d s".formatted(minutes, seconds) : "%d min".formatted(minutes);
        }
        return "%d s".formatted(seconds);
    }

    private static String counted(BigDecimal value, String one, String few, String many) {
        return count(value) + " " + form(value, one, few, many);
    }

    /** Polish noun forms; fractions take the last one. */
    private static String form(BigDecimal value, String one, String few, String many) {
        if (!integer(value)) {
            return many;
        }
        long number = value.longValue();
        if (number == 1) {
            return one;
        }
        boolean isFew = number % 10 >= 2 && number % 10 <= 4 && (number % 100 < 12 || number % 100 > 14);
        return isFew ? few : many;
    }

    /** Whole counts as they are; a small fraction keeps up to two decimals, a large one is rounded. */
    private static String count(BigDecimal value) {
        return integer(value) || value.compareTo(FRACTION_LIMIT) >= 0 ? whole(value) : number(value, TWO_DECIMALS);
    }

    private static boolean integer(BigDecimal value) {
        return value.stripTrailingZeros().scale() <= 0;
    }

    private static String whole(BigDecimal value) {
        return number(value, "#,##0");
    }

    private static String number(BigDecimal value, String pattern) {
        DecimalFormat format = new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(POLISH));
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(value);
    }
}
