package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengePhase;
import cloud.cholewa.sweatdeadline.challenge.ChallengeUnit;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.GarminSource;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.DeltaQuality;
import cloud.cholewa.sweatdeadline.challenge.Forecast;
import cloud.cholewa.sweatdeadline.challenge.ForecastStatus;
import cloud.cholewa.sweatdeadline.challenge.Standing;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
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

    private Report.Morning morning(LocalDate date, DayChanges yesterday, List<ChallengeView> current, SyncState sync,
                                   List<ChallengeView> endedWeeks) {
        return composer.morning(date, yesterday, current, sync, endedWeeks, List.of(), List.of());
    }

    @Test
    void remindsAboutChallengesNotJoinedWithTheRunningOnesFirstAndWhatWaitingCosts() {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of(), SampleData.available(), List.of());

        assertThat(report.offers().running()).singleElement().satisfies(offer -> {
            assertThat(offer.name()).isEqualTo("Bieganie – etap 4");
            assertThat(offer.detail().replace('\u00a0', ' ')).isEqualTo("Cel: 300 km · do 31 grudnia, zostało 14 dni");
            assertThat(offer.note().replace('\u00a0', ' ')).isEqualTo(
                "Trwa od 17 dni. Dołączając dziś potrzebujesz 21,4 km dziennie zamiast 9,7 km na starcie.");
        });
        assertThat(report.offers().upcoming()).singleElement().satisfies(offer -> {
            assertThat(offer.name()).isEqualTo("Miesiąc kroków");
            assertThat(offer.detail().replace('\u00a0', ' ')).isEqualTo("Cel: 300 000 kroków · od 1 stycznia do 31 stycznia");
            assertThat(offer.note()).isEqualTo("Start za 14 dni.");
        });
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);
        assertThat(message.text()).contains("WYZWANIA, DO KTÓRYCH NIE DOŁĄCZYŁEŚ", "Już trwają", "Startują wkrótce");
        assertThat(message.html()).contains("Wyzwania, do których nie dołączyłeś", "Nie interesuje mnie");
    }

    @Test
    void anUpcomingChallengeWithoutAnEndDateStillMakesAnOffer() {
        AvailableView open = new AvailableView(3, "Step Month", "challenge_total_step_300k_2027_01", 4,
            ChallengeUnit.STEPS, 5, null, LocalDate.of(2027, 1, 1), null, ChallengePhase.UPCOMING, 14L, null, null,
            null, null, null, null);

        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of(), List.of(open), List.of());

        assertThat(report.offers().upcoming()).singleElement()
            .satisfies(offer -> assertThat(offer.detail()).isEqualTo("od 1 stycznia"));
    }

    @Test
    void sumsUpTheFollowedStreaksInOneLineAndSaysNothingWhenThereAreNone() {
        Report.Morning with = composer.morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of(), List.of(), streaks());
        Report.Morning without = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of());
        ReportRenderer renderer = new ReportRenderer(SampleData.properties());

        assertThat(with.streaks()).extracting(Report.Streak::name, Report.Streak::progress)
            .containsExactly(tuple("Thirty Good Nights", "9 z 30 dni (30%)"),
                tuple("Hundred Yoga Sessions", "40 z 100 aktywności (40%)"));
        assertThat(with.streaks()).extracting(Report.Streak::icon).containsExactly("😴", "🧘");
        assertThat(BadgeIcons.icon("unknown_thing", 3)).isEqualTo("🚴");
        assertThat(BadgeIcons.icon(null, null)).isEqualTo("🏅");
        assertThat(renderer.render(without).text()).doesNotContain("SERIE I ODZNAKI");
        assertThat(renderer.render(without).html()).doesNotContain("Serie i odznaki");
    }

    @Test
    void aFailingBadgeReadWarnsAboutItselfWithoutClaimingTheChallengesAreIncomplete() {
        SyncState fresh = SampleData.fresh();
        SourceProblem problem = new SourceProblem(GarminSource.BADGE_PROGRESS, GarminProblem.REFUSED, "FORBIDDEN",
            fresh.lastRun().startedAt());
        SyncState sync = new SyncState(null, false, false, fresh.lastRun(), fresh.lastSuccessfulRun(), false,
            List.of(problem), null, null, null);

        Report.Morning report = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(), sync, List.of());

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).singleElement().asString()
            .contains("serie i odznaki").doesNotContain("starsze dane", "niepełn");
    }

    @Test
    void theEveningSaysNothingAboutStreaks() {
        Report.Evening report = evening().evening(SampleData.TODAY, SampleData.today(), SampleData.current(),
            SampleData.readAt(20, 59), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.text()).doesNotContain("SERIE I ODZNAKI");
    }

    @Test
    void saysTheUnitOnceWhenProgressAndTargetShareIt() {
        assertThat(PolishFormat.progress(BigDecimal.valueOf(9), BigDecimal.valueOf(30), ChallengeUnit.DAYS))
            .isEqualTo("9 z 30 dni");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(40), BigDecimal.valueOf(100), ChallengeUnit.ACTIVITIES))
            .isEqualTo("40 z 100 aktywności");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(12500), BigDecimal.valueOf(50000), ChallengeUnit.DISTANCE_M))
            .isEqualTo("12,5 z 50 km");
    }

    @Test
    void keepsEachUnitWordWhenTheyDiffer() {
        assertThat(PolishFormat.progress(BigDecimal.ONE, BigDecimal.valueOf(30), ChallengeUnit.DAYS))
            .isEqualTo("1 dzień z 30 dni");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(9000), BigDecimal.valueOf(36000), ChallengeUnit.SECONDS))
            .isEqualTo("2 h 30 min z 10 h");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(800), BigDecimal.valueOf(1500), ChallengeUnit.SWIM_M))
            .isEqualTo("800 m z 1,5 km");
    }

    @Test
    void aUnitWithoutAWordAndAnUnknownUnitDoNotBreakTheLine() {
        assertThat(PolishFormat.progress(BigDecimal.valueOf(3), BigDecimal.TEN, ChallengeUnit.COUNT)).isEqualTo("3 z 10");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(3), BigDecimal.TEN, ChallengeUnit.NONE)).isEqualTo("3 z 10");
        assertThat(PolishFormat.progress(BigDecimal.valueOf(3), BigDecimal.TEN, ChallengeUnit.UNKNOWN))
            .isEqualTo("3 z 10 (jednostka nieznana)");
    }

    private static List<BadgeView> streaks() {
        return List.of(
            new BadgeView(1, "Thirty Good Nights", "sleep_30_days", 7, ChallengeUnit.DAYS, 4, BigDecimal.valueOf(30),
                BigDecimal.valueOf(9), 30, BigDecimal.valueOf(21), true, 2, null, null, null, null),
            new BadgeView(2, "Hundred Yoga Sessions", "yoga_100_times", 1, ChallengeUnit.ACTIVITIES, 3,
                BigDecimal.valueOf(100), BigDecimal.valueOf(40), 40, BigDecimal.valueOf(60), false, 0, null, null, null,
                null));
    }

    @Test
    void saysNothingAboutChallengesNotJoinedWhenThereAreNone() {
        Report.Morning report = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
            SampleData.fresh(), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.text()).doesNotContain("NIE DOŁĄCZYŁEŚ");
        assertThat(message.html()).doesNotContain("nie dołączyłeś");
    }

    @Test
    void sortsYesterdayByHowGoodTheFigureIs() {
        Report.Changes yesterday = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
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
        Report.Morning report = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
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

        Report.Morning morning = morning(SampleData.TODAY, SampleData.day(), current, SampleData.fresh(), List.of());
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
        Report.Morning report = morning(SampleData.TODAY, SampleData.day(), List.of(SampleData.weekly(
            new Standing(2, true, new BigDecimal("23756"), new BigDecimal("1240"), null))), SampleData.fresh(), List.of());

        assertThat(report.ranking()).extracting(entry -> spaced(entry.gap()))
            .containsExactly("Przewaga 1 240 kroków nad 4. miejscem · 3 dni, do 20 grudnia");
    }

    @Test
    void anEndedWeekIsNotCalledMissed() {
        DayChanges ended = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(),
            List.of(SampleData.weekly(new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null))),
            List.of());

        Report.Morning report = morning(SampleData.TODAY, ended, List.of(), SampleData.fresh(), List.of());

        assertThat(report.yesterday().missed()).isEmpty();
    }

    @Test
    void anEndedWeekIsReportedAsNotFinalUntilItIsSettled() {
        List<ChallengeView> ended = List.of(SampleData.endedWeek(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)));

        Report.Morning report = morning(SampleData.TODAY, SampleData.day(), List.of(), SampleData.fresh(), ended);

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

        Report.Morning morning = morning(SampleData.TODAY, SampleData.day(), List.of(), SampleData.fresh(), ended);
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

    private static List<ChallengeView> withForecasts(List<ChallengeView> views) {
        return views.stream().map(ReportComposerTest::forecasted).toList();
    }

    private static String spaced(String text) {
        return text.replace('\u00a0', ' ');
    }

    @Test
    void leavesFinishedChallengesOutOfTheDaysProgress() {
        DayChanges finished = SampleData.day(
            SampleData.entry(SampleData.CARDIO, DeltaQuality.COMPLETE, "600"),
            SampleData.entry(SampleData.CARDIO, DeltaQuality.NO_DATA, null));

        Report.Changes yesterday = morning(SampleData.TODAY, finished, List.of(), SampleData.fresh(), List.of())
            .yesterday();

        assertThat(yesterday.progressed()).isEmpty();
        assertThat(yesterday.unknown()).isEmpty();
        assertThat(yesterday.unchanged()).isZero();
    }

    @Test
    void warnsWhenGarminWasNotReadToday() {
        Report.Morning report = morning(SampleData.TODAY, SampleData.yesterday(), SampleData.current(),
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

        assertThat(morning(SampleData.TODAY, nothing, List.of(), SampleData.read(SyncStatus.PARTIAL), List.of()).warnings())
            .singleElement().asString().contains("niepełna");
        assertThat(morning(SampleData.TODAY, nothing, List.of(), SampleData.neverRead(), List.of()).warnings())
            .singleElement().asString().contains("żadnych danych");
    }

    /** Also leaves the sample the owner reviews in target/report-sample. */
    @Test
    void rendersBothBodies() throws Exception {
        Report.Morning report = composer.morning(SampleData.TODAY, SampleData.yesterday(), withForecasts(withWeekly()),
            SampleData.fresh(), List.of(), SampleData.available(), streaks());
        ReportRenderer renderer = new ReportRenderer(SampleData.properties());

        ReportMessage message = renderer.render(report);

        assertThat(message.subject()).isEqualTo("Sweat Deadline · 18 grudnia: do nadrobienia: 3");
        assertThat(message.text()).contains("PLAN NA DZIŚ", "Bieg na 50 mil", "Brak danych (to nie znaczy zero): Medytacje",
            "RANKING KROKÓW", "do podium", "SERIE I ODZNAKI",
            "Thirty Good Nights: 9 z 30 dni (30%) · ");
        assertThat(message.html()).contains("Plan na dziś", "Miesiąc kroków", "https://app.example.test", "Serie i odznaki");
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
        Report report = evening().evening(SampleData.TODAY, SampleData.today(), withForecasts(withWeekly()),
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

    @Test
    void sayInTheMorningWhenTheGoalIsReachedAndWhatIsAtRisk() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::forecasted).toList();

        Report.Morning report = morning(SampleData.TODAY, SampleData.yesterday(), current, SampleData.fresh(),
            List.of());

        Report.Card run = report.today().behind().getFirst();
        assertThat(run.forecast().warn()).isTrue();
        assertThat(run.forecast().text())
            .isEqualTo("Zagrożone: przy obecnym tempie cel dopiero 5 stycznia, 5 dni po terminie");
        Report.Row steps = report.today().onTrack().getFirst();
        assertThat(steps.forecast().warn()).isFalse();
        assertThat(steps.forecast().text()).isEqualTo("Prognoza: cel 29 grudnia, 2 dni przed końcem");
        assertThat(report.today().onTrack().getLast().forecast()).isNull();
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);
        assertThat(message.text()).contains("Zagrożone: przy obecnym tempie cel dopiero 5 stycznia");
        assertThat(message.html()).contains("Prognoza: cel 29 grudnia, 2 dni przed końcem");
    }

    @Test
    void aForecastFlagPutsAChallengeOnTheEveningRiskList() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::lateSteps).toList();

        Report.Evening report = evening().evening(SampleData.TODAY, SampleData.today(), current,
            SampleData.readAt(20, 59), List.of());

        assertThat(report.atRisk()).extracting(Report.Risk::name)
            .containsExactly("Bieg na 50 mil", "Spalanie kalorii", "Aktywny miesiąc", "Miesiąc kroków");
        assertThat(report.atRisk().getLast().forecast().text()).contains("po terminie");
    }

    /** The run is late, the steps are on time, the walk has too few days. */
    private static ChallengeView lateSteps(ChallengeView view) {
        return view.name().equals("Step Month")
            ? SampleData.withForecast(view, new Forecast(ForecastStatus.LATE, true, SampleData.TODAY.plusDays(20), 7L,
            new BigDecimal("900"), 7, false))
            : view;
    }

    @Test
    void anUnrealisticGoalIsNamedSoAndIsNotOnTheEveningRiskList() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::unrealisticRun).toList();

        Report.Evening evening = evening().evening(SampleData.TODAY, SampleData.today(), current,
            SampleData.readAt(20, 59), List.of());
        Report.Morning morning = morning(SampleData.TODAY, SampleData.yesterday(), current,
            SampleData.fresh(), List.of());

        assertThat(evening.atRisk()).extracting(Report.Risk::name)
            .contains("Spalanie kalorii").doesNotContain("Bieg na 50 mil");
        Report.Forecast note = morning.today().lost().getFirst().forecast();
        assertThat(note.warn()).isFalse();
        assertThat(note.text()).startsWith("Nierealne: potrzeba");
        assertThat(morning.today().behind()).extracting(Report.Card::name)
            .contains("Spalanie kalorii").doesNotContain("Bieg na 50 mil");
        assertThat(morning.today().lost()).extracting(Report.Row::name).containsExactly("Bieg na 50 mil");
    }

    @Test
    void aGoalWithinReachOfOneSessionIsNotFlaggedAndSaysSo() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::withinReachRun).toList();

        Report.Morning morning = morning(SampleData.TODAY, SampleData.yesterday(), current,
            SampleData.fresh(), List.of());

        Report.Forecast note = morning.today().behind().stream().filter(card -> card.name().equals("Bieg na 50 mil"))
            .findFirst().orElseThrow().forecast();
        assertThat(note.warn()).isFalse();
        assertThat(note.text()).isEqualTo("W zasięgu: wystarczy jeden aktywny dzień");
    }

    @Test
    void aGoalWithinReachIsNotOnTheEveningRiskList() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::withinReachRun).toList();

        Report.Evening evening = evening().evening(SampleData.TODAY, SampleData.today(), current,
            SampleData.readAt(20, 59), List.of());

        assertThat(evening.atRisk()).extracting(Report.Risk::name)
            .contains("Spalanie kalorii").doesNotContain("Bieg na 50 mil");
    }

    private static ChallengeView withinReachRun(ChallengeView view) {
        return view.name().equals("Run 50 Miles")
            ? SampleData.withForecast(view, new Forecast(ForecastStatus.WITHIN_REACH, false, null, null,
            new BigDecimal("900"), 7, false))
            : view;
    }

    private static ChallengeView unrealisticRun(ChallengeView view) {
        return view.name().equals("Run 50 Miles")
            ? SampleData.withForecast(view, new Forecast(ForecastStatus.UNREALISTIC, false, null, null,
            new BigDecimal("900"), 7, false))
            : view;
    }

    private static ChallengeView forecasted(ChallengeView view) {
        return switch (view.name()) {
            case "Run 50 Miles" -> SampleData.withForecast(view, new Forecast(ForecastStatus.LATE, true,
                SampleData.TODAY.plusDays(18), 5L, new BigDecimal("1000"), 7, false));
            case "Walk 15 Hours" -> SampleData.withForecast(view, new Forecast(ForecastStatus.TOO_FEW_DAYS, false,
                null, null, null, 1, false));
            case "Step Month" -> SampleData.withForecast(view, new Forecast(ForecastStatus.ON_TIME, false,
                SampleData.TODAY.plusDays(11), -2L, new BigDecimal("9000"), 7, false));
            default -> view;
        };
    }

    private static ReportComposer evening() {
        return new ReportComposer(Clock.fixed(SampleData.at(SampleData.TODAY, 21, 0), SampleData.WARSAW), SampleData.properties());
    }

    @Test
    void escapesNamesAndShowsStaleDataInTheSubject() {
        Report.Morning report = morning(SampleData.TODAY,
            SampleData.day(SampleData.entry(SampleData.unknown("<b>Own & new</b>"), DeltaQuality.COMPLETE, "1")),
            List.of(), SampleData.neverRead(), List.of());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.html()).contains("&lt;b&gt;Own &amp; new&lt;/b&gt;").doesNotContain("<b>Own");
        assertThat(message.subject()).contains("nieaktualne dane", "wszystko zgodnie z planem");
        assertThat(message.text()).contains("Nic do nadrobienia.");
    }
}
