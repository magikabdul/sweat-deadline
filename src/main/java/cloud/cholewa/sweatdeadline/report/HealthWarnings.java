package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.GarminSource;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

/**
 * The e-mail warnings about Garmin sources that stopped working, worded like the banner of the UI
 * (docs/reports/morning-email.md, "Warnings").
 */
final class HealthWarnings {

    private HealthWarnings() {
    }

    static List<String> of(List<SourceProblem> problems, Function<Instant, String> time) {
        return problems.stream().map(problem -> of(problem, time)).toList();
    }

    private static String of(SourceProblem problem, Function<Instant, String> time) {
        String lastRead = lastRead(problem.lastGoodRead(), time);
        return switch (problem.problem()) {
            case LOGIN -> "Garmin wymaga ponownego logowania (tools/garmin-login) – dane wyzwań nie odświeżają się (%s)."
                .formatted(lastRead);
            case REFUSED -> "Garmin nie odpowiada na zapytania o %s (%s). Aplikacja próbuje dalej sama."
                .formatted(label(problem.source()), lastRead);
            case CHANGED -> "Garmin zmienił odpowiedź dla: %s (%s). Aplikacja nie potrafi jej odczytać – potrzebna poprawka kodu."
                .formatted(label(problem.source()), lastRead);
        };
    }

    private static String lastRead(Instant read, Function<Instant, String> time) {
        return read == null ? "nigdy nie odczytano" : "ostatni dobry odczyt: " + time.apply(read);
    }

    private static String label(GarminSource source) {
        return switch (source) {
            case BADGE -> "listę wyzwań Garmin";
            case VIRTUAL -> "wyzwania wirtualne";
            case AD_HOC -> "tygodniowe wyzwanie krokowe";
            case AVAILABLE -> "nowe wyzwania do dołączenia";
            case null -> "wyzwania";
        };
    }
}
