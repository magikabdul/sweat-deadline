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

    private static final String LOGIN =
        "Garmin wymaga ponownego logowania (tools/garmin-login) – dane wyzwań nie odświeżają się (%s).";

    private HealthWarnings() {
    }

    /**
     * @param pausedUntil end of the pause of the automatic synchronisations, when one is running; the watch warning
     *                    then says the hourly refresh does not run either
     */
    static List<String> of(List<SourceProblem> problems, Function<Instant, String> time, Instant pausedUntil) {
        return problems.stream().map(problem -> of(problem, time, pausedUntil)).toList();
    }

    private static String of(SourceProblem problem, Function<Instant, String> time, Instant pausedUntil) {
        String lastRead = lastRead(problem.lastGoodRead(), time);
        return switch (problem.source()) {
            case WATCH -> watch(problem, lastRead, pausedUntil == null ? null : time.apply(pausedUntil));
            case null, default -> list(problem, lastRead);
        };
    }

    private static String list(SourceProblem problem, String lastRead) {
        return switch (problem.problem()) {
            case LOGIN -> LOGIN.formatted(lastRead);
            case REFUSED -> "Garmin nie odpowiada na zapytania o %s (%s). Aplikacja próbuje dalej sama."
                .formatted(label(problem.source()), lastRead);
            case CHANGED -> "Garmin zmienił odpowiedź dla: %s (%s). Aplikacja nie potrafi jej odczytać – potrzebna poprawka kodu."
                .formatted(label(problem.source()), lastRead);
        };
    }

    /**
     * Less severe than a list: the data is read, only the refresh right after an upload is lost. While the
     * synchronisations are paused too (a 429 on the check pauses both) even the hourly refresh does not run.
     */
    private static String watch(SourceProblem problem, String lastRead, String pausedUntil) {
        return switch (problem.problem()) {
            case LOGIN -> LOGIN.formatted(lastRead);
            case REFUSED -> pausedUntil == null ? hourly(lastRead) : paused(lastRead, pausedUntil);
            case CHANGED -> ("Garmin zmienił odpowiedź na pytanie o czas wysłania danych przez zegarek (%s). Postęp"
                + " wyzwań odświeża się więc mniej więcej raz na godzinę, a nie zaraz po synchronizacji zegarka"
                + " – potrzebna poprawka kodu.").formatted(lastRead);
        };
    }

    private static String hourly(String lastRead) {
        return ("Nie można sprawdzić, kiedy zegarek wysłał dane do Garmin (%s). Postęp wyzwań odświeża się więc"
            + " mniej więcej raz na godzinę, a nie zaraz po synchronizacji zegarka. Aplikacja próbuje dalej sama.")
            .formatted(lastRead);
    }

    private static String paused(String lastRead, String pausedUntil) {
        return ("Nie można sprawdzić, kiedy zegarek wysłał dane do Garmin (%s), a po błędach Garmin automatyczne"
            + " odświeżanie postępu jest wstrzymane do %s; poranna i wieczorna synchronizacja, e-maile i przycisk"
            + " synchronizacji działają.").formatted(lastRead, pausedUntil);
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
            case BADGE_PROGRESS -> "serie i odznaki";
            case WATCH -> "zegarek";
            case null -> "wyzwania";
        };
    }
}
