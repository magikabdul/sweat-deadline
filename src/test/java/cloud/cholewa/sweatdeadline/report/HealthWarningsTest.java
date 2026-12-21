package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.challenge.GarminSource;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HealthWarningsTest {

    private static final Instant READ = Instant.parse("2026-12-16T22:45:00Z");

    @Test
    void aNeededLoginIsToldToTheOwner() {
        List<String> warnings = HealthWarnings.of(List.of(new SourceProblem(null, GarminProblem.LOGIN, null, READ)),
            at -> "16 gru, 23:45", null);

        assertThat(warnings).singleElement().asString()
            .contains("ponownego logowania", "tools/garmin-login", "ostatni dobry odczyt: 16 gru, 23:45");
    }

    @Test
    void aRefusalNamesTheSourceAndPromisesRetries() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.VIRTUAL, GarminProblem.REFUSED, "FORBIDDEN", READ)), at -> "x", null);

        assertThat(warnings).singleElement().asString()
            .contains("wyzwania wirtualne", "próbuje dalej sama");
    }

    @Test
    void aChangedAnswerSaysTheCodeHasToBeFixedAndAnUnreadSourceSaysSo() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.AD_HOC, GarminProblem.CHANGED, "BAD_RESPONSE", null)), at -> "x", null);

        assertThat(warnings).singleElement().asString()
            .contains("zmienił odpowiedź", "tygodniowe wyzwanie krokowe", "poprawka kodu", "nigdy nie odczytano");
    }

    @Test
    void noProblemsNoWarnings() {
        assertThat(HealthWarnings.of(List.of(), at -> "x", null)).isEmpty();
    }

    @Test
    void aFailingWatchCheckSaysTheRefreshIsOnlyHourly() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.WATCH, GarminProblem.REFUSED, "UNAVAILABLE", READ)), at -> "16 gru, 23:45", null);

        assertThat(warnings).singleElement().asString()
            .contains("Nie można sprawdzić, kiedy zegarek wysłał dane", "raz na godzinę", "ostatni dobry odczyt: 16 gru, 23:45",
                "próbuje dalej sama")
            .doesNotContain("wstrzymane");
    }

    @Test
    void aRateLimitedWatchCheckSaysTheAutomaticRefreshIsPausedAndTheButtonStillWorks() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.WATCH, GarminProblem.REFUSED, "RATE_LIMITED", READ)),
            at -> at.equals(READ) ? "16 gru, 23:45" : "17 gru, 01:00", Instant.parse("2026-12-17T00:00:00Z"));

        assertThat(warnings).singleElement().asString()
            .contains("Garmin ogranicza liczbę zapytań", "wstrzymane do 17 gru, 01:00", "przycisk synchronizacji działają")
            .doesNotContain("raz na godzinę");
    }

    @Test
    void aRateLimitedWatchCheckWithoutARunningPauseDoesNotNameAnEndTime() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.WATCH, GarminProblem.REFUSED, "RATE_LIMITED", READ)), at -> "x", null);

        assertThat(warnings).singleElement().asString()
            .contains("jest chwilowo wstrzymane;")
            .doesNotContain("wstrzymane do");
    }

    @Test
    void aChangedWatchAnswerNeedsACodeFix() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(GarminSource.WATCH, GarminProblem.CHANGED, "BAD_RESPONSE", null)), at -> "x", null);

        assertThat(warnings).singleElement().asString()
            .contains("czas wysłania danych przez zegarek", "raz na godzinę", "poprawka kodu", "nigdy nie odczytano");
    }
}
