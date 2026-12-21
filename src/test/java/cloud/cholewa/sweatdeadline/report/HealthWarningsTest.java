package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;

import cloud.cholewa.sweatdeadline.challenge.ChallengeSource;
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
            at -> "16 gru, 23:45");

        assertThat(warnings).singleElement().asString()
            .contains("ponownego logowania", "tools/garmin-login", "ostatni dobry odczyt: 16 gru, 23:45");
    }

    @Test
    void aRefusalNamesTheSourceAndPromisesRetries() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(ChallengeSource.VIRTUAL, GarminProblem.REFUSED, "FORBIDDEN", READ)), at -> "x");

        assertThat(warnings).singleElement().asString()
            .contains("wyzwania wirtualne", "próbuje dalej sama");
    }

    @Test
    void aChangedAnswerSaysTheCodeHasToBeFixedAndAnUnreadSourceSaysSo() {
        List<String> warnings = HealthWarnings.of(
            List.of(new SourceProblem(ChallengeSource.AD_HOC, GarminProblem.CHANGED, "BAD_RESPONSE", null)), at -> "x");

        assertThat(warnings).singleElement().asString()
            .contains("zmienił odpowiedź", "tygodniowe wyzwanie krokowe", "poprawka kodu", "nigdy nie odczytano");
    }

    @Test
    void noProblemsNoWarnings() {
        assertThat(HealthWarnings.of(List.of(), at -> "x")).isEmpty();
    }
}
