package cloud.cholewa.sweatdeadline.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengePhase;
import cloud.cholewa.sweatdeadline.challenge.ChallengeUnit;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.DeltaQuality;
import cloud.cholewa.sweatdeadline.challenge.Forecast;
import cloud.cholewa.sweatdeadline.challenge.ForecastStatus;
import cloud.cholewa.sweatdeadline.challenge.GarminSource;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import cloud.cholewa.sweatdeadline.challenge.Standing;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import cloud.cholewa.sweatdeadline.garmin.GarminProblem;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ReportComposerTest {

    private final ReportComposer composer = new ReportComposer(SampleData.CLOCK, SampleData.properties());

    private static ReportSources.ReportSourcesBuilder sources(DayChanges day, List<ChallengeView> current,
                                                                SyncState sync) {
        return ReportSources.builder().day(day).current(current).sync(sync);
    }

    private Report.Morning morning(DayChanges yesterday, List<ChallengeView> current, SyncState sync) {
        return composer.morning(SampleData.TODAY, sources(yesterday, current, sync).build());
    }

    private Report.Morning morning(ReportSources sources) {
        return composer.morning(SampleData.TODAY, sources);
    }

    private static ReportComposer evening() {
        return new ReportComposer(Clock.fixed(SampleData.at(SampleData.TODAY, 23, 0), SampleData.WARSAW),
            SampleData.properties());
    }

    private static Report.Evening evening(DayChanges today, List<ChallengeView> current, SyncState sync) {
        return evening().evening(SampleData.TODAY, sources(today, current, sync).build());
    }

    @Test
    void sumsUpTheChallengesNotJoinedInOneLineWithTheNearestStart() {
        Report.Morning report = morning(sources(SampleData.yesterday(), SampleData.current(), SampleData.fresh())
            .available(SampleData.available()).build());

        assertThat(report.offers()).isEqualTo(
            "2 do wyboru, w tym już trwających: 1. Najbliższy start 1 stycznia: „Miesiąc kroków”.");
    }

    @Test
    void fortyOffersStayOneLineAndTheListIsLeftToTheApplication() {
        List<AvailableView> offers = IntStream.rangeClosed(1, 40).mapToObj(ReportComposerTest::offer).toList();

        Report.Morning report = morning(sources(SampleData.yesterday(), SampleData.current(), SampleData.fresh())
            .available(offers).build());
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.offers()).startsWith("40 do wyboru. Najbliższy start 2 stycznia:");
        assertThat(message.text()).contains("NOWE WYZWANIA", "40 do wyboru", "Pełna lista jest w aplikacji")
            .doesNotContain("Cel: ", "Start za");
        assertThat(message.html()).contains("Nowe wyzwania", "40 do wyboru").doesNotContain("Start za");
    }

    private static AvailableView offer(int number) {
        return new AvailableView(number, "Step Month", "challenge_total_step_300k_2027_01", 4, ChallengeUnit.STEPS, 5,
            new BigDecimal("300000"), LocalDate.of(2027, 1, 1).plusDays(number), LocalDate.of(2027, 1, 31),
            ChallengePhase.UPCOMING, 14L + number, null, 31L, new BigDecimal("9677.419"), new BigDecimal("9677.419"),
            null, null);
    }

    @Test
    void anUpcomingChallengeWithoutAnEndDateStillMakesAnOffer() {
        AvailableView open = new AvailableView(3, "Step Month", "challenge_total_step_300k_2027_01", 4,
            ChallengeUnit.STEPS, 5, null, LocalDate.of(2027, 1, 1), null, ChallengePhase.UPCOMING, 14L, null, null,
            null, null, null, null);

        Report.Morning report = morning(sources(SampleData.yesterday(), SampleData.current(), SampleData.fresh())
            .available(List.of(open)).build());

        assertThat(report.offers()).isEqualTo("1 do wyboru. Najbliższy start 1 stycznia: „Miesiąc kroków”.");
    }

    @Test
    void saysNothingAboutChallengesNotJoinedWhenThereAreNone() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.offers()).isNull();
        assertThat(message.text()).doesNotContain("NOWE WYZWANIA");
        assertThat(message.html()).doesNotContain("Nowe wyzwania");
    }

    @Test
    void sumsUpTheFollowedStreaksInOneLineAndSaysNothingWhenThereAreNone() {
        Report.Morning with = morning(sources(SampleData.yesterday(), SampleData.current(), SampleData.fresh())
            .followed(streaks()).build());
        Report.Morning without = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());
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

        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), sync);

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).singleElement().asString()
            .contains("serie i odznaki").doesNotContain("starsze dane", "niepełn");
    }

    @Test
    void theEveningSaysNothingAboutStreaksOffersOrRisks() {
        Report.Evening report = evening(SampleData.today(), SampleData.current(), SampleData.readAt(22, 59));

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.text()).doesNotContain("SERIE I ODZNAKI", "NOWE WYZWANIA", "ZAGROŻONE", "RANKING");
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

    @Test
    void countsTheNounInTheRightPolishForm() {
        assertThat(PolishFormat.counted(1, "odznaka", "odznaki", "odznak")).isEqualTo("1 odznaka");
        assertThat(PolishFormat.counted(3, "odznaka", "odznaki", "odznak")).isEqualTo("3 odznaki");
        assertThat(PolishFormat.counted(5, "odznaka", "odznaki", "odznak")).isEqualTo("5 odznak");
    }

    private static List<BadgeView> streaks() {
        return List.of(
            new BadgeView(1, "Thirty Good Nights", "sleep_30_days", 7, ChallengeUnit.DAYS, 4, BigDecimal.valueOf(30),
                BigDecimal.valueOf(9), 30, BigDecimal.valueOf(21), true, 2, null, null, null, null),
            new BadgeView(2, "Hundred Yoga Sessions", "yoga_100_times", 1, ChallengeUnit.ACTIVITIES, 3,
                BigDecimal.valueOf(100), BigDecimal.valueOf(40), 40, BigDecimal.valueOf(60), false, 0, null, null, null,
                null));
    }

    private static BadgeView earnedYesterday() {
        return new BadgeView(4, "Thirty Good Nights", "sleep_30_days", 7, ChallengeUnit.DAYS, 4,
            BigDecimal.valueOf(30), BigDecimal.valueOf(30), 100, BigDecimal.ZERO, true, 1,
            SampleData.TODAY.minusDays(1), null, null, null);
    }

    private static BadgeView earnedBadge(LocalDate earned) {
        return new BadgeView(3, "Hundred Yoga Sessions", "yoga_100_times", 1, ChallengeUnit.ACTIVITIES, 3,
            BigDecimal.valueOf(100), BigDecimal.valueOf(100), 100, BigDecimal.ZERO, false, 1, earned, null, null,
            null);
    }

    @Test
    void theMorningIsNotAboutYesterdayAtAll() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.text()).doesNotContain("WCZORAJ", "Miesiąc kroków", "Brak danych", "Nowe wyzwania");
        assertThat(message.html()).doesNotContain("Wczoraj, ", "Brak zanotowanych postępów");
    }

    @Test
    void plansTodayWithTheChallengesToSaveFirstAndTheOnesCloseToDoneApart() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).isEmpty();
        assertThat(report.today().behind()).extracting(Report.Card::name)
            .containsExactly("Bieg na 50 mil", "Spalanie kalorii");
        assertThat(report.today().near()).singleElement().satisfies(near -> {
            assertThat(near.name()).isEqualTo("Aktywny miesiąc");
            assertThat(near.percent()).isEqualTo(95);
            assertThat(near.missing()).endsWith("ostatni dzień!").startsWith("Brakuje 1");
        });
        assertThat(report.today().onTrack()).isEqualTo(2);
        assertThat(report.today().lost()).isZero();
    }

    @Test
    void theChallengesOnTrackAndOutOfReachAreOnlyCounted() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::unrealisticRun).toList();

        Report.Morning report = morning(SampleData.yesterday(), current, SampleData.fresh());
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.today().lost()).isEqualTo(1);
        assertThat(report.today().behind()).extracting(Report.Card::name).containsExactly("Spalanie kalorii");
        assertThat(message.text()).contains("Na dobrej drodze: 2. Poza zasięgiem: 1 (lista w aplikacji).")
            .doesNotContain("Bieg na 50 mil");
        assertThat(message.html()).contains("Na dobrej drodze: 2. Poza zasięgiem: 1");
    }

    @Test
    void aGoalWithinReachOfOneSessionIsCloseToDoneNotToSave() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::withinReachRun).toList();

        Report.Morning report = morning(SampleData.yesterday(), current, SampleData.fresh());

        assertThat(report.today().behind()).extracting(Report.Card::name).containsExactly("Spalanie kalorii");
        Report.Near near = report.today().near().stream().filter(entry -> entry.name().equals("Bieg na 50 mil"))
            .findFirst().orElseThrow();
        assertThat(near.forecast().warn()).isFalse();
        assertThat(near.forecast().text()).isEqualTo("W zasięgu: wystarczy jeden aktywny dzień");
    }

    @Test
    void sayInTheMorningWhenTheGoalIsLateAndNothingOtherwise() {
        List<ChallengeView> current = SampleData.current().stream().map(ReportComposerTest::forecasted).toList();

        Report.Morning report = morning(SampleData.yesterday(), current, SampleData.fresh());

        Report.Card run = report.today().behind().getFirst();
        assertThat(run.forecast().warn()).isTrue();
        assertThat(run.forecast().text())
            .isEqualTo("Zagrożone: przy obecnym tempie cel dopiero 5 stycznia, 5 dni po terminie");
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);
        assertThat(message.text()).contains("Zagrożone: przy obecnym tempie cel dopiero 5 stycznia");
        assertThat(message.html()).contains("Zagrożone: przy obecnym tempie cel dopiero 5 stycznia");
    }

    @Test
    void theSubjectCountsWhatToSaveAndWhatIsCloseToDone() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.subject()).isEqualTo("Sweat Deadline · 18 grudnia: do uratowania: 2, prawie gotowe: 1");
    }

    @Test
    void aChallengeThatEndedWithoutItsGoalIsNamedInTheMorning() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.fresh());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.missed()).containsExactly("Szybki marsz");
        assertThat(message.text()).contains("Wczoraj zakończone bez celu: Szybki marsz");
    }

    @Test
    void anEndedWeekIsNotCalledMissed() {
        DayChanges ended = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(),
            List.of(SampleData.weekly(new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null))),
            List.of());

        Report.Morning report = morning(ended, List.of(), SampleData.fresh());

        assertThat(report.missed()).isEmpty();
    }

    @Test
    void theWeeklyStepsHaveTheirOwnSectionAndNoPlan() {
        List<ChallengeView> current = List.of(SampleData.weekly(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)));

        Report.Morning morning = morning(SampleData.day(), current, SampleData.fresh());
        Report.Evening evening = evening(SampleData.day(), current, SampleData.fresh());
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(evening);

        assertThat(morning.today().behind()).isEmpty();
        assertThat(morning.today().near()).isEmpty();
        assertThat(morning.today().onTrack()).isZero();
        assertThat(message.text()).doesNotContain("RANKING");
        assertThat(morning.ranking()).singleElement().satisfies(entry -> {
            assertThat(entry.name()).isEqualTo("Tygodniowe 50 tys. kroków");
            assertThat(spaced(entry.place())).isEqualTo("5. miejsce · 24 996 kroków");
            assertThat(spaced(entry.gap())).isEqualTo("Brakuje 3 412 kroków do podium · 3 dni, do 20 grudnia");
        });
    }

    @Test
    void aRunningWeekIsLeftOutWhileThePodiumIsOutOfReach() {
        List<ChallengeView> current = List.of(SampleData.weekly(
            new Standing(9, false, new BigDecimal("80000"), new BigDecimal("60000"), null)));

        Report.Morning report = morning(SampleData.day(), current, SampleData.fresh());

        assertThat(report.ranking()).isEmpty();
    }

    @Test
    void onThePodiumTheWeeklyStepsShowTheLead() {
        Report.Morning report = morning(SampleData.day(), List.of(SampleData.weekly(
            new Standing(2, true, new BigDecimal("23756"), new BigDecimal("1240"), null))), SampleData.fresh());

        assertThat(report.ranking()).extracting(entry -> spaced(entry.gap()))
            .containsExactly("Przewaga 1 240 kroków nad 4. miejscem · 3 dni, do 20 grudnia");
    }

    @Test
    void anEndedWeekIsReportedAsNotFinalUntilItIsSettled() {
        List<ChallengeView> ended = List.of(SampleData.endedWeek(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)));

        Report.Morning report = morning(sources(SampleData.day(), List.of(), SampleData.fresh())
            .endedWeeks(ended).build());

        assertThat(report.ranking()).singleElement().satisfies(entry -> assertThat(spaced(entry.gap())).isEqualTo(
            "Poza podium, do podium zabrakło 3 412 kroków · tydzień do 17 grudnia, "
                + "stan z ostatniego odczytu, wynik jeszcze nieostateczny"));
    }

    @Test
    void theFinalResultIsReportedInTheMorning() {
        Instant yesterdayAfternoon = SampleData.TODAY.minusDays(1).atTime(12, 45).atZone(ZoneId.of("Europe/Warsaw"))
            .toInstant();
        List<ChallengeView> ended = List.of(SampleData.endedWeek(
            new Standing(2, true, new BigDecimal("23756"), new BigDecimal("1240"), yesterdayAfternoon)));

        Report.Morning morning = morning(sources(SampleData.day(), List.of(), SampleData.fresh())
            .endedWeeks(ended).build());

        assertThat(morning.ranking()).singleElement().satisfies(entry -> {
            assertThat(spaced(entry.place())).isEqualTo("2. miejsce · 24 996 kroków");
            assertThat(spaced(entry.gap())).isEqualTo(
                "Na podium, przewaga 1 240 kroków nad 4. miejscem · tydzień do 17 grudnia, wynik końcowy");
        });
    }

    @Test
    void namesWhatWasEarnedAfterTheEveningEmailWentOut() {
        LocalDateTime lateYesterday = SampleData.TODAY.minusDays(1).atTime(23, 30);
        LocalDateTime earlyYesterday = SampleData.TODAY.minusDays(1).atTime(22, 0);
        ChallengeView late = SampleData.earnedAt(SampleData.CALORIES, lateYesterday);
        ChallengeView early = SampleData.earnedAt(SampleData.RUN, earlyYesterday);
        ChallengeView thisNight = SampleData.earnedAt(SampleData.STEPS, SampleData.TODAY.atTime(2, 10));
        DayChanges yesterday = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(late, early),
            List.of(), List.of());

        Report.Morning report = morning(sources(yesterday, List.of(thisNight), SampleData.fresh())
            .eveningSentAt(SampleData.at(SampleData.TODAY.minusDays(1), 23, 10))
            .earnedBadges(List.of(earnedBadge(SampleData.TODAY))).build());
        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.overnight()).containsExactly("Spalanie kalorii", "Miesiąc kroków", "Hundred Yoga Sessions");
        assertThat(message.text()).contains("ZDOBYTE W NOCY", "🏅 Spalanie kalorii");
        assertThat(message.html()).contains("Zdobyte w nocy");
    }

    @Test
    void withoutAnEveningEmailEverythingEarnedYesterdayIsNamed() {
        ChallengeView early = SampleData.earnedAt(SampleData.RUN, SampleData.TODAY.minusDays(1).atTime(9, 0));
        DayChanges yesterday = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(early),
            List.of(), List.of());

        Report.Morning report = morning(yesterday, List.of(), SampleData.fresh());

        assertThat(report.overnight()).containsExactly("Bieg na 50 mil");
    }

    @Test
    void saysNothingOvernightWhenNothingWasEarned() {
        Report.Morning report = morning(SampleData.day(), SampleData.current(), SampleData.fresh());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.overnight()).isEmpty();
        assertThat(message.text()).doesNotContain("ZDOBYTE W NOCY");
        assertThat(message.html()).doesNotContain("Zdobyte w nocy");
    }

    private static String spaced(String text) {
        return text.replace('\u00a0', ' ');
    }

    @Test
    void leavesFinishedChallengesOutOfTheDaysProgress() {
        DayChanges finished = SampleData.day(
            SampleData.entry(SampleData.CARDIO, DeltaQuality.COMPLETE, "600"),
            SampleData.entry(SampleData.CARDIO, DeltaQuality.NO_DATA, null));

        Report.Changes today = evening(finished, List.of(), SampleData.readAt(22, 59)).today();

        assertThat(today.progressed()).isEmpty();
        assertThat(today.unknown()).isEmpty();
        assertThat(today.unchanged()).isZero();
    }

    @Test
    void warnsWhenGarminWasNotReadToday() {
        Report.Morning report = morning(SampleData.yesterday(), SampleData.current(), SampleData.staleAndLoggedOut());

        assertThat(report.stale()).isTrue();
        assertThat(report.warnings()).hasSize(2);
        assertThat(report.warnings().get(0)).contains("ponownego logowania");
        assertThat(report.warnings().get(1)).contains("Nie udało się dziś pobrać", "16 gru, 23:45");
    }

    @Test
    void warnsAboutAPartialRunAndAboutNoDataAtAll() {
        DayChanges nothing = new DayChanges(SampleData.TODAY.minusDays(1), List.of(), List.of(), List.of(), List.of(),
            List.of());

        assertThat(morning(nothing, List.of(), SampleData.read(SyncStatus.PARTIAL)).warnings())
            .singleElement().asString().contains("niepełna");
        assertThat(morning(nothing, List.of(), SampleData.neverRead()).warnings())
            .singleElement().asString().contains("żadnych danych");
    }

    /** Also leaves the sample the owner reviews in target/report-sample. */
    @Test
    void rendersBothBodies() throws Exception {
        Report.Morning report = morning(sources(SampleData.yesterday(), withForecasts(withWeekly()), SampleData.fresh())
            .available(SampleData.available()).followed(streaks()).build());
        ReportRenderer renderer = new ReportRenderer(SampleData.properties());

        ReportMessage message = renderer.render(report);

        assertThat(message.subject()).isEqualTo("Sweat Deadline · 18 grudnia: do uratowania: 2, prawie gotowe: 1");
        assertThat(message.text()).contains("DO URATOWANIA DZIŚ", "Bieg na 50 mil", "PRAWIE GOTOWE", "RANKING KROKÓW",
            "do podium", "NOWE WYZWANIA", "SERIE I ODZNAKI", "Thirty Good Nights: 9 z 30 dni (30%) · ");
        assertThat(message.html()).contains("Do uratowania dziś", "Prawie gotowe", "https://app.example.test",
            "Serie i odznaki");
        Path sample = Files.createDirectories(Path.of("target", "report-sample"));
        Files.writeString(sample.resolve("report.html"), message.html(), StandardCharsets.UTF_8);
        Files.writeString(sample.resolve("report.txt"), message.subject() + "\n\n" + message.text(), StandardCharsets.UTF_8);
    }

    @Test
    void sumsUpTheEveningWithTheBadgesEarnedAndTheProgressMade() {
        Report.Evening report = evening().evening(SampleData.TODAY, sources(SampleData.today(), SampleData.current(),
            SampleData.readAt(22, 59)).earnedBadges(List.of(earnedBadge(SampleData.TODAY),
            earnedYesterday())).build());

        assertThat(report.stale()).isFalse();
        assertThat(report.warnings()).isEmpty();
        assertThat(report.today().progressed()).extracting(Report.Line::name, Report.Line::note)
            .containsExactly(tuple("Miesiąc kroków", null), tuple("Bieg na 50 mil", null),
                tuple("Czas na spacer", "zawiera też wcześniejsze dni, od 17 gru, 23:45"));
        assertThat(report.today().unchanged()).isEqualTo(2);
        assertThat(report.earned()).containsExactly("Intensywne cardio", "Hundred Yoga Sessions");
        assertThat(report.quiet()).isFalse();
        assertThat(report.closing()).startsWith("Stan na 23:00").contains("Dziś i wczoraj");
    }

    @Test
    void qualifiesAnEveningFigureCountedOnlyFromTheFirstReadingOfTheDay() {
        Report.Evening report = evening(
            SampleData.day(SampleData.sinceFirstReading(SampleData.RUN, "3000"),
                SampleData.sinceFirstReading(SampleData.CALORIES, "0")),
            List.of(), SampleData.readAt(22, 59));

        assertThat(report.today().progressed()).singleElement().satisfies(line -> {
            assertThat(line.amount()).startsWith("≥ +");
            assertThat(line.note()).isEqualTo("liczone od pierwszego odczytu, 18 gru, 06:40");
        });
        assertThat(report.today().unchanged()).isZero();
        assertThat(report.today().incomplete()).containsExactly("Spalanie kalorii");
    }

    @Test
    void callsTheEveningFiguresStaleWhenOnlyTheMorningReadWorked() {
        Report.Evening report = evening(SampleData.today(), List.of(), SampleData.readAt(6, 40));

        assertThat(report.stale()).isTrue();
        assertThat(report.warnings()).singleElement().asString().contains("Nie udało się teraz pobrać", "06:40");
    }

    /** Also leaves the sample the owner reviews in target/report-sample. */
    @Test
    void rendersTheEveningBodies() throws Exception {
        Report report = evening().evening(SampleData.TODAY, sources(SampleData.today(), withForecasts(withWeekly()),
            SampleData.readAt(22, 59)).earnedBadges(List.of(earnedBadge(SampleData.TODAY))).build());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(message.subject())
            .isEqualTo("Sweat Deadline · 18 grudnia wieczorem: 2 odznaki, ruch w 3 wyzwaniach");
        assertThat(message.text()).contains("ZDOBYTE DZIŚ", "🏅 Intensywne cardio", "POSTĘP DZIŚ", "Stan na 23:00", "zegarek");
        assertThat(message.html()).contains("Zdobyte dziś", "Postęp dziś", "Dziś i wczoraj");
        Path sample = Files.createDirectories(Path.of("target", "report-sample"));
        Files.writeString(sample.resolve("evening.html"), message.html(), StandardCharsets.UTF_8);
        Files.writeString(sample.resolve("evening.txt"), message.subject() + "\n\n" + message.text(),
            StandardCharsets.UTF_8);
    }

    @Test
    void aQuietEveningIsStillSentAndSaysSo() {
        Report.Evening report = evening(SampleData.day(), List.of(), SampleData.readAt(22, 59));

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.quiet()).isTrue();
        assertThat(message.subject()).endsWith("bez odznak i bez postępu");
        assertThat(message.text()).contains("Dziś bez odznak i bez postępu.").doesNotContain("ZDOBYTE");
        assertThat(message.html()).contains("Dziś bez odznak i bez postępu.");
    }

    @Test
    void anEveningWithOnlyABadgeIsNotQuiet() {
        Report.Evening report = evening().evening(SampleData.TODAY, sources(SampleData.day(), List.of(),
            SampleData.readAt(22, 59)).earnedBadges(List.of(earnedBadge(SampleData.TODAY))).build());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(report);

        assertThat(report.quiet()).isFalse();
        assertThat(message.subject()).endsWith("1 odznaka");
        assertThat(message.text()).doesNotContain("Dziś bez odznak");
    }

    private static List<ChallengeView> withWeekly() {
        return Stream.concat(SampleData.current().stream(), Stream.of(SampleData.weekly(
            new Standing(5, false, new BigDecimal("28408"), new BigDecimal("3412"), null)))).toList();
    }

    private static List<ChallengeView> withForecasts(List<ChallengeView> views) {
        return views.stream().map(ReportComposerTest::forecasted).toList();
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

    @Test
    void escapesNamesAndShowsStaleDataInTheSubject() {
        Report.Evening evening = evening(
            SampleData.day(SampleData.entry(SampleData.unknown("<b>Own & new</b>"), DeltaQuality.COMPLETE, "1")),
            List.of(), SampleData.neverRead());
        Report.Morning morning = morning(SampleData.day(), List.of(), SampleData.neverRead());

        ReportMessage message = new ReportRenderer(SampleData.properties()).render(evening);
        ReportMessage morningMessage = new ReportRenderer(SampleData.properties()).render(morning);

        assertThat(message.html()).contains("&lt;b&gt;Own &amp; new&lt;/b&gt;").doesNotContain("<b>Own");
        assertThat(morningMessage.subject()).contains("nieaktualne dane", "wszystko zgodnie z planem");
        assertThat(morningMessage.text()).contains("Nic do nadrobienia.");
    }
}
