package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.DeltaQuality;
import cloud.cholewa.sweatdeadline.challenge.Standing;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ReportComposerTest {

    private final ReportComposer composer = new ReportComposer(SampleData.CLOCK, SampleData.properties());

    @Test
    void sortsYesterdayByHowGoodTheFigureIs() {
        Report.Changes yesterday = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of()).yesterday();

        assertThat(yesterday.progressed()).extracting(Report.Line::name, Report.Line::note)
            .containsExactly(
                tuple("Miesiąc kroków", null),
                tuple("Bieg na 50 mil", null),
                tuple("Spalanie kalorii",
                    "brak wieczornego odczytu, reszta trafi do dzisiejszego wyniku"),
                tuple("Czas na spacer", "zawiera też wcześniejsze dni, od 15 gru, 23:45"));
        assertThat(yesterday.progressed()).extracting(Report.Line::amount)
            .map(amount -> amount.replace('\u00a0', ' '))
            .containsExactly("+11 240 kroków", "+8,2 km", "co najmniej +310 kcal", "≈ +1 h 10 min");
        assertThat(yesterday.unchanged()).isEqualTo(1);
        assertThat(yesterday.unknown()).containsExactly("Medytacje");
        assertThat(yesterday.baseline()).containsExactly("K2");
        assertThat(yesterday.incomplete()).containsExactly("Polubienia");
        assertThat(yesterday.joined()).containsExactly("Spacer weekendowy");
        assertThat(yesterday.earned()).isEmpty();
        assertThat(yesterday.missed()).containsExactly("Szybki marsz");
    }

    @Test
    void plansTodayWithTheChallengesToCatchUpFirst() {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of());

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).isEmpty();
        assertThat(report.today().behind()).extracting(Report.Card::name)
            .containsExactly("Bieg na 50 mil", "Spalanie kalorii", "Aktywny miesiąc");
        assertThat(report.today().behind().getLast().remaining()).endsWith("ostatni dzień!");
        assertThat(report.today().onTrack()).extracting(Report.Row::name)
            .containsExactly("Miesiąc kroków", "Czas na spacer");
        assertThat(report.today().withoutPace()).isEqualTo(1);
        assertThat(report.today().upcoming()).isEqualTo(1);
    }

    @Test
    void theWeeklyStepsHaveTheirOwnSectionAndNoPlanOrRisk() {
        List<ChallengeView> current = List.of(SampleData.weekly(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)));

        Report.Morning morning = composer.morning(SampleData.TODAY, SampleData.day(), current, SampleData.fresh(), List.of());
        Report.Evening evening = composer.evening(SampleData.TODAY, SampleData.day(), current, SampleData.fresh(), List.of());

        assertThat(morning.today().behind()).isEmpty();
        assertThat(morning.today().onTrack()).isEmpty();
        assertThat(morning.today().withoutPace()).isZero();
        assertThat(evening.atRisk()).isEmpty();
        assertThat(evening.ranking()).isEqualTo(morning.ranking());
        assertThat(morning.ranking()).singleElement().satisfies(entry -> {
            assertThat(entry.name()).isEqualTo("Tygodniowe 50 tys. kroków");
            assertThat(spaced(entry.place())).isEqualTo("5. miejsce · 24 996 kroków");
            assertThat(spaced(entry.gap())).isEqualTo("Brakuje 3 412 kroków do podium · 3 dni, do 20 grudnia");
        });
    }

    @Test
    void onThePodiumTheWeeklyStepsShowTheLead() {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.day(), List.of(SampleData.weekly(
            new Standing(2, true, new BigDecimal("23756"), new BigDecimal("1240"), null))), SampleData.fresh(), List.of());

        assertThat(report.ranking()).extracting(entry -> spaced(entry.gap()))
            .containsExactly("Przewaga 1 240 kroków nad 4. miejscem · 3 dni, do 20 grudnia");
    }

    @Test
    void anEndedWeekIsNotCalledMissed() {
        DayChanges ended = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(),
            List.of(SampleData.weekly(new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null))),
            List.of());

        Report.Morning report = composer.morning(SampleData.TODAY, ended, List.of(), SampleData.fresh(), List.of());

        assertThat(report.yesterday().missed()).isEmpty();
    }

    @Test
    void anEndedWeekIsReportedAsNotFinalUntilItIsSettled() {
        List<ChallengeView> ended = List.of(SampleData.endedWeek(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)));

        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.day(), List.of(), SampleData.fresh(), ended);

        assertThat(report.ranking()).singleElement().satisfies(entry -> assertThat(spaced(entry.gap())).isEqualTo(
            "Poza podium, do podium zabrakło 3 412 kroków · tydzień do 17 grudnia, "
                + "stan z ostatniego odczytu, wynik jeszcze nieostateczny"));
    }

    @Test
    void theFinalResultIsReportedOnceByEachKindOfEmail() {
        Instant yesterdayAfternoon = SampleData.TODAY.minusDays(1).atTime(12, 45).atZone(ZoneId.of("Europe/Warsaw"))
            .toInstant();
        List<ChallengeView> ended = List.of(SampleData.endedWeek(
            new Standing(2, true, new BigDecimal("23756"), new BigDecimal("1240"), yesterdayAfternoon)));

        Report.Morning morning = composer.morning(SampleData.TODAY, SampleData.day(), List.of(), SampleData.fresh(), ended);
        Report.Evening evening = composer.evening(SampleData.TODAY, SampleData.day(), List.of(), SampleData.fresh(), ended);

        assertThat(morning.ranking()).singleElement().satisfies(entry -> {
            assertThat(spaced(entry.place())).isEqualTo("2. miejsce · 24 996 kroków");
            assertThat(spaced(entry.gap())).isEqualTo(
                "Na podium, przewaga 1 240 kroków nad 4. miejscem · tydzień do 17 grudnia, wynik końcowy");
        });
        // the evening e-mail of that day already had it
        assertThat(evening.ranking()).isEmpty();
    }

    private static List<ChallengeView> withWeekly() {
        return Stream.concat(SampleData.current().stream(), Stream.of(SampleData.weekly(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)))).toList();
    }

    private static String spaced(String text) {
        return text.replace('\u00a0', ' ');
    }

    @Test
    void leavesFinishedChallengesOutOfTheDaysProgress() {
        DayChanges finished = SampleData.day(
            SampleData.entry(SampleData.CARDIO, DeltaQuality.COMPLETE, "600"),
            SampleData.entry(SampleData.CARDIO, DeltaQuality.NO_DATA, null));

        Report.Changes yesterday = composer.morning(SampleData.TODAY, finished, List.of(), SampleData.fresh(), List.of())
            .yesterday();

        assertThat(yesterday.progressed()).isEmpty();
        assertThat(yesterday.unknown()).isEmpty();
        assertThat(yesterday.unchanged()).isZero();
    }

    @Test
    void warnsWhenGarminWasNotReadToday() {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.staleAndLoggedOut(), List.of());

        assertThat(report.stale()).isTrue();
        assertThat(report.warnings()).hasSize(2);
        assertThat(report.warnings().get(0)).contains("ponownego logowania");
        assertThat(report.warnings().get(1)).contains("Nie udało się dziś pobrać", "16 gru, 23:45");
    }

    @Test
    void warnsAboutAPartialRunAndAboutNoDataAtAll() {
        DayChanges nothing = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(), List.of(),
            List.of());

        assertThat(composer.morning(SampleData.TODAY, nothing, List.of(), SampleData.read(SyncStatus.PARTIAL), List.of()).warnings())
            .singleElement().asString().contains("niepełna");
        assertThat(composer.morning(SampleData.TODAY, nothing, List.of(), SampleData.neverRead(), List.of()).warnings())
            .singleElement().asString().contains("żadnych danych");
    }

    /** Also leaves the sample the owner reviews in target/report-sample. */
    @Test
    void rendersBothBodies() throws Exception {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), withWeekly(),
            SampleData.fresh(), List.of());
        ReportRenderer renderer = new ReportRenderer(SampleData.properties());

        ReportMessage message = renderer.render(report);

        assertThat(message.subject()).isEqualTo("Sweat Deadline · 18 grudnia: do nadrobienia: 3");
        assertThat(message.text()).contains("PLAN NA DZIŚ", "Bieg na 50 mil", "Brak danych (to nie znaczy zero): Medytacje",
            "RANKING KROKÓW", "do podium");
        assertThat(message.html()).contains("Plan na dziś", "Miesiąc kroków", "https://app.example.test");
        Path sample = Files.createDirectories(Path.of("target", "report-sample"));
        Files.writeString(sample.resolve("report.html"), message.html(), StandardCharsets.UTF_8);
        Files.writeString(sample.resolve("report.txt"), message.subject() + "\n\n" + message.text(), StandardCharsets.UTF_8);
    }

    @Test
    void sumsUpTheEveningWithWhatIsAtRiskTomorrow() {
        Report.Evening report = evening().evening(SampleData.TODAY, SampleData.today(), SampleData.current(),
            SampleData.readAt(20, 59), List.of());

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).isEmpty();
        assertThat(report.today().progressed()).extracting(Report.Line::name, Report.Line::note)
            .containsExactly(tuple("Miesiąc kroków", null), tuple("Bieg na 50 mil", null),
                tuple("Czas na spacer", "zawiera też wcześniejsze dni, od 17 gru, 23:45"));
        assertThat(report.today().unchanged()).isEqualTo(2);
        assertThat(report.today().earned()).containsExactly("Intensywne cardio");
        assertThat(report.today().missed()).isEmpty();
        assertThat(report.atRisk()).extracting(Report.Risk::name)
            .containsExactly("Bieg na 50 mil", "Spalanie kalorii", "Aktywny miesiąc");
        assertThat(report.atRisk().getFirst().demand()).startsWith("od jutra").endsWith("dziennie");
        assertThat(report.atRisk().getLast().detail()).endsWith("kończy się dziś o północy!");
    }

    @Test
    void qualifiesAnEveningFigureCountedOnlyFromTheFirstReadingOfTheDay() {
        Report.Evening report = evening().evening(SampleData.TODAY,
            SampleData.day(SampleData.sinceFirstReading(SampleData.RUN, "3000"),
                SampleData.sinceFirstReading(SampleData.CALORIES, "0")),
            List.of(), SampleData.readAt(20, 59), List.of());

        assertThat(report.today().progressed()).singleElement().satisfies(line -> {
            assertThat(line.amount()).startsWith("≥ +");
            assertThat(line.note()).isEqualTo("liczone od pierwszego odczytu, 18 gru, 06:40");
        });
        assertThat(report.today().unchanged()).isZero();
        assertThat(report.today().incomplete()).containsExactly("Spalanie kalorii");
    }

    @Test
    void callsTheEveningFiguresStaleWhenOnlyTheMorningReadWorked() {
        Report.Evening report = evening().evening(SampleData.TODAY, SampleData.today(), List.of(),
            SampleData.readAt(6, 40), List.of());

        assertThat(report.stale()).isTrue();
        assertThat(report.warnings()).singleElement().asString().contains("Nie udało się teraz pobrać", "06:40");
    }

    /** Also leaves the sample the owner reviews in target/report-sample. */
    @Test
    void rendersTheEveningBodies() throws Exception {
        Report report = evening().evening(SampleData.TODAY, SampleData.today(), withWeekly(),
            SampleData.readAt(20, 59), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.subject()).isEqualTo("Sweat Deadline · 18 grudnia wieczorem: zagrożone jutro: 3");
        assertThat(message.text()).contains("DZIŚ, 18 grudnia", "ZAGROŻONE JUTRO", "zegarek");
        assertThat(message.html()).contains("Dziś, 18 grudnia", "Ranking kroków", "Zagrożone jutro", "od jutra");
        Path sample = Files.createDirectories(Path.of("target", "report-sample"));
        Files.writeString(sample.resolve("evening.html"), message.html(), StandardCharsets.UTF_8);
        Files.writeString(sample.resolve("evening.txt"), message.subject() + "\n\n" + message.text(),
            StandardCharsets.UTF_8);
    }

    @Test
    void saysSoWhenNothingIsAtRisk() {
        Report report = evening().evening(SampleData.TODAY, SampleData.day(), List.of(), SampleData.readAt(20, 59), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.subject()).endsWith("nic nie jest zagrożone");
        assertThat(message.text()).contains("Nic nie jest zagrożone");
        assertThat(message.html()).contains("Nic nie jest zagrożone");
    }

    private static ReportComposer evening() {
        return new ReportComposer(Clock.fixed(SampleData.at(SampleData.TODAY, 21, 0), SampleData.WARSAW), SampleData.properties());
    }

    @Test
    void escapesNamesAndShowsStaleDataInTheSubject() {
        Report.Morning report = composer.morning(SampleData.TODAY,
            SampleData.day(SampleData.entry(SampleData.unknown("<b>Own & new</b>"), DeltaQuality.COMPLETE, "1")),
            List.of(), SampleData.neverRead(), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.html()).contains("&lt;b&gt;Own &amp; new&lt;/b&gt;").doesNotContain("<b>Own");
        assertThat(message.subject()).contains("nieaktualne dane", "wszystko zgodnie z planem");
        assertThat(message.text()).contains("Nic do nadrobienia.");
    }
}
