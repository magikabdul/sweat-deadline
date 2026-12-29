package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
import cloud.cholewa.sweatdeadline.challenge.ChallengeKind;
import cloud.cholewa.sweatdeadline.challenge.ChallengePhase;
import cloud.cholewa.sweatdeadline.challenge.ChallengeSource;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.DayProgress;
import cloud.cholewa.sweatdeadline.challenge.Forecast;
import cloud.cholewa.sweatdeadline.challenge.ForecastStatus;
import cloud.cholewa.sweatdeadline.challenge.Pace;
import cloud.cholewa.sweatdeadline.challenge.PaceStatus;
import cloud.cholewa.sweatdeadline.challenge.SourceProblem;
import cloud.cholewa.sweatdeadline.challenge.Standing;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Puts the report together from the read side, saying how good each figure is (docs/reports/morning-email.md).
 */
@Component
@RequiredArgsConstructor
class ReportComposer {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /** How old the last Garmin read may be for the evening figures to count as today's. */
    private static final Duration EVENING_FRESHNESS = Duration.ofHours(1);

    private final Clock clock;
    private final ReportProperties properties;

    Report.Morning morning(LocalDate date, DayChanges yesterday, List<ChallengeView> current, SyncState sync,
                           List<ChallengeView> endedWeeks, List<AvailableView> available, List<BadgeView> streaks) {
        boolean stale = notReadToday(date, sync);
        return new Report.Morning(date, stale, warnings(ReportKind.MORNING, stale, "dziś", sync), watch(date, sync),
            changes(yesterday, joined(date, yesterday, current), List.of(), titles(yesterday.ended().stream()
                .filter(ReportComposer::missed).toList())),
            today(withoutRanked(current)), ranking(current, reported(endedWeeks, date.minusDays(1))), offers(available),
            streaks.stream().map(ReportComposer::streak).toList());
    }

    private static Report.Streak streak(BadgeView view) {
        return new Report.Streak(BadgeIcons.icon(view.badgeKey(), view.categoryId()),
            ChallengeTitles.title(view.badgeKey(), view.name()), progress(view));
    }

    private static String progress(BadgeView view) {
        return "%s (%d%%)".formatted(PolishFormat.progress(view.progress(), view.target(), view.unit()), view.percent());
    }

    /** Running challenges first, the longest running (the most expensive to wait for) at the top. */
    private static Report.Offers offers(List<AvailableView> available) {
        return new Report.Offers(offered(available, ChallengePhase.RUNNING), offered(available, ChallengePhase.UPCOMING));
    }

    private static List<Report.Offer> offered(List<AvailableView> available, ChallengePhase phase) {
        return available.stream().filter(view -> inPhase(view, phase)).map(ReportComposer::offer).toList();
    }

    private static boolean inPhase(AvailableView view, ChallengePhase phase) {
        return view.phase() == phase;
    }

    private static Report.Offer offer(AvailableView view) {
        return new Report.Offer(ChallengeTitles.icon(view.badgeKey(), view.categoryId()),
            ChallengeTitles.title(view.badgeKey(), view.name()), offerDetail(view), offerNote(view));
    }

    private static String offerDetail(AvailableView view) {
        String goal = view.goal() == null ? "" : "Cel: %s · ".formatted(PolishFormat.amount(view.goal(), view.unit()));
        return goal + switch (view.phase()) {
            case UPCOMING -> starts(view);
            default -> until(view);
        };
    }

    private static String starts(AvailableView view) {
        String from = "od " + PolishFormat.day(view.startDate());
        return view.endDate() == null ? from : "%s do %s".formatted(from, PolishFormat.day(view.endDate()));
    }

    private static String until(AvailableView view) {
        return view.endDate() == null
            ? "bez terminu"
            : "do %s, zostało %s".formatted(PolishFormat.day(view.endDate()), PolishFormat.days(view.daysLeft()));
    }

    private static String offerNote(AvailableView view) {
        return switch (view.phase()) {
            case UPCOMING -> "Start za %s.".formatted(PolishFormat.days(view.daysToStart()));
            default -> runningNote(view);
        };
    }

    /** What waiting has cost: the pace joining today would need, against the one the challenge asked for at its start. */
    private static String runningNote(AvailableView view) {
        String running = view.daysRunning() == null || view.daysRunning() == 0
            ? "Zaczyna się dziś."
            : "Trwa od %s.".formatted(PolishFormat.days(view.daysRunning()));
        boolean paced = view.requiredPerDay() != null && view.plannedPerDay() != null && view.daysRunning() != null
            && view.daysRunning() > 0;
        return paced
            ? "%s Dołączając dziś potrzebujesz %s dziennie zamiast %s na starcie."
            .formatted(running, PolishFormat.amount(view.requiredPerDay(), view.unit()),
                PolishFormat.amount(view.plannedPerDay(), view.unit()))
            : running;
    }

    /** What is not earned at the end of the evening is not missed yet: it is listed as at risk. */
    Report.Evening evening(LocalDate date, DayChanges today, List<ChallengeView> current, SyncState sync,
                           List<ChallengeView> endedWeeks) {
        boolean stale = notReadRecently(sync);
        return new Report.Evening(date, stale, warnings(ReportKind.EVENING, stale, "teraz", sync), watch(date, sync),
            changes(today, titles(today.joined()), titles(today.earned()), List.of()),
            withoutRanked(current).stream().filter(ReportComposer::atRisk).map(ReportComposer::risk).toList(),
            ranking(current, reported(endedWeeks, date)));
    }

    /** The weekly step challenge has no pace: it is in its own section, never among the plans or the risks. */
    private static List<ChallengeView> withoutRanked(List<ChallengeView> current) {
        return current.stream().filter(view -> !ranked(view)).toList();
    }

    private static boolean ranked(ChallengeView view) {
        return view.source() == ChallengeSource.AD_HOC;
    }

    /** An ended week is reported while its result is not final, and with the e-mail that follows the final one. */
    private List<ChallengeView> reported(List<ChallengeView> endedWeeks, LocalDate finalSince) {
        return endedWeeks.stream().filter(view -> news(view, finalSince)).toList();
    }

    private boolean news(ChallengeView view, LocalDate finalSince) {
        Standing standing = view.standing();
        return standing != null && (standing.finalAt() == null || !dayOf(standing.finalAt()).isBefore(finalSince));
    }

    /** The ended weeks first, then the running one. */
    private static List<Report.Ranking> ranking(List<ChallengeView> current, List<ChallengeView> ended) {
        return Stream.concat(ended.stream().map(ReportComposer::resultEntry),
            current.stream().filter(ReportComposer::rankedAndStarted).map(ReportComposer::rankingEntry)).toList();
    }

    private static Report.Ranking resultEntry(ChallengeView view) {
        return new Report.Ranking(ChallengeTitles.icon(view), ChallengeTitles.title(view), place(view),
            "%s · tydzień do %s, %s".formatted(result(view), PolishFormat.day(view.endDate()), finality(view.standing())));
    }

    private static String result(ChallengeView view) {
        Standing standing = view.standing();
        if (standing.gap() == null) {
            return standing.onPodium() ? "Na podium" : "Poza podium";
        }
        String steps = PolishFormat.amount(standing.gap(), view.unit());
        return standing.onPodium()
            ? "Na podium, przewaga %s nad 4. miejscem".formatted(steps)
            : "Poza podium, do podium zabrakło %s".formatted(steps);
    }

    private static String finality(Standing standing) {
        return standing.finalAt() == null
            ? "stan z ostatniego odczytu, wynik jeszcze nieostateczny"
            : "wynik końcowy";
    }

    private static boolean rankedAndStarted(ChallengeView view) {
        return ranked(view) && !upcoming(view);
    }

    private static Report.Ranking rankingEntry(ChallengeView view) {
        return new Report.Ranking(ChallengeTitles.icon(view), ChallengeTitles.title(view), place(view),
            "%s · %s".formatted(gap(view), deadline(view)));
    }

    private static String place(ChallengeView view) {
        String steps = PolishFormat.amount(progress(view), view.unit());
        return view.standing() == null ? steps : "%d. miejsce · %s".formatted(view.standing().rank(), steps);
    }

    private static String gap(ChallengeView view) {
        Standing standing = view.standing();
        if (standing == null) {
            return "Miejsce w rankingu nieznane";
        }
        if (standing.gap() == null) {
            return standing.onPodium() ? "Nikogo poniżej podium" : "Strata do podium nieznana";
        }
        String steps = PolishFormat.amount(standing.gap(), view.unit());
        return standing.onPodium()
            ? "Przewaga %s nad 4. miejscem".formatted(steps)
            : "Brakuje %s do podium".formatted(steps);
    }

    /** The morning report is about yesterday, so only a read of its own day makes it fresh. */
    private boolean notReadToday(LocalDate date, SyncState sync) {
        return sync.lastSuccessfulRun() == null || dayOf(sync.lastSuccessfulRun().startedAt()).isBefore(date);
    }

    /** The evening report is about today, so a morning read says little about it. */
    private boolean notReadRecently(SyncState sync) {
        return sync.lastSuccessfulRun() == null
            || sync.lastSuccessfulRun().startedAt().isBefore(clock.instant().minus(EVENING_FRESHNESS));
    }

    private String watch(LocalDate date, SyncState sync) {
        return sync.watchUploadedAt() == null ? null : "Dane z zegarka z " + uploadTime(date, sync.watchUploadedAt());
    }

    /** The time alone for the day of the e-mail, with the date for an earlier one. */
    private String uploadTime(LocalDate date, Instant uploaded) {
        return dayOf(uploaded).equals(date)
            ? PolishFormat.time(uploaded, clock.getZone())
            : PolishFormat.dateTime(uploaded, clock.getZone());
    }

    private boolean watchSilent(ReportKind kind, SyncState sync) {
        return sync.watchUploadedAt() != null
            && sync.watchUploadedAt().isBefore(clock.instant().minus(properties.watchMaxAge(kind)));
    }

    private List<String> warnings(ReportKind kind, boolean stale, String when, SyncState sync) {
        List<String> warnings = new ArrayList<>();
        warnings.addAll(HealthWarnings.of(sync.problems(), at -> PolishFormat.dateTime(at, clock.getZone()), sync.syncBackoffUntil()));
        if (stale) {
            warnings.add(staleWarning(when, sync));
        }
        if (watchSilent(kind, sync)) {
            warnings.add("Zegarek nie wysłał nowych danych od %s – liczby mogą być niepełne."
                .formatted(PolishFormat.dateTime(sync.watchUploadedAt(), clock.getZone())));
        }
        if (!stale && noListProblems(sync) && sync.lastRun() != null && sync.lastRun().status() != SyncStatus.OK) {
            warnings.add("Ostatnia synchronizacja była niepełna – część wyzwań może mieć starsze dane.");
        }
        return warnings;
    }

    private static boolean noListProblems(SyncState sync) {
        return sync.problems().stream().noneMatch(SourceProblem::affectsLists);
    }

    private String staleWarning(String when, SyncState sync) {
        if (sync.lastSuccessfulRun() == null) {
            return "Nie ma jeszcze żadnych danych z Garmina.";
        }
        String readAt = PolishFormat.dateTime(sync.lastSuccessfulRun().startedAt(), clock.getZone());
        return "Nie udało się %s pobrać danych z Garmina. Poniżej stan z %s.".formatted(when, readAt);
    }

    /** Finished challenges have no progress to report; only the evening e-mail names the day's new ones. */
    private Report.Changes changes(DayChanges day, List<String> joined, List<String> earned, List<String> missed) {
        Map<Group, List<DayChanges.Entry>> groups = day.challenges().stream()
            .filter(ReportComposer::measured)
            .filter(entry -> stillOpen(entry, day.date()))
            .collect(Collectors.groupingBy(ReportComposer::group, () -> new EnumMap<>(Group.class), Collectors.toList()));
        return new Report.Changes(
            day.date(),
            entries(groups, Group.PROGRESSED).stream().map(this::line).toList(),
            entries(groups, Group.UNCHANGED).size(),
            names(entries(groups, Group.INCOMPLETE)),
            names(entries(groups, Group.UNKNOWN)),
            names(entries(groups, Group.BASELINE)),
            joined,
            earned,
            missed);
    }

    /** Those first seen yesterday, and those the morning synchronisation found after the last evening one. */
    private List<String> joined(LocalDate date, DayChanges day, List<ChallengeView> current) {
        Stream<ChallengeView> thisMorning = current.stream().filter(view -> joinedSeenOn(view, date));
        return Stream.concat(day.joined().stream(), thisMorning).map(ChallengeTitles::title).distinct().toList();
    }

    private boolean joinedSeenOn(ChallengeView view, LocalDate date) {
        return view.joinedSeenAt() != null && dayOf(view.joinedSeenAt()).equals(date);
    }

    private Report.Line line(DayChanges.Entry entry) {
        ChallengeView challenge = entry.challenge();
        DayProgress progress = entry.progress();
        String amount = PolishFormat.signed(progress.delta(), challenge.unit());
        return new Report.Line(ChallengeTitles.icon(challenge), ChallengeTitles.title(challenge),
            qualified(progress, amount), note(progress));
    }

    private static String qualified(DayProgress progress, String amount) {
        return switch (progress.quality()) {
            case NOT_CLOSED -> "co najmniej " + amount;
            case SPANS_DAYS -> "≈ " + amount;
            case PARTIAL -> "≥ " + amount;
            case IN_PROGRESS -> inProgress(progress, amount);
            case COMPLETE, FROM_START, BASELINE, NO_DATA -> amount;
        };
    }

    /** Without a reading of an earlier day, the day's figure counts only from its first reading. */
    private static boolean sinceFirstReading(DayProgress progress) {
        return progress.date().equals(progress.baseDate());
    }

    private static String inProgress(DayProgress progress, String amount) {
        if (progress.includesEarlierDays()) {
            return "≈ " + amount;
        }
        return sinceFirstReading(progress) ? "≥ " + amount : amount;
    }

    private String inProgressNote(DayProgress progress) {
        if (progress.includesEarlierDays()) {
            return earlierDaysNote(progress);
        }
        return sinceFirstReading(progress) ? firstReadingNote(progress) : null;
    }

    private String firstReadingNote(DayProgress progress) {
        return "liczone od pierwszego odczytu, " + since(progress);
    }

    private String note(DayProgress progress) {
        return switch (progress.quality()) {
            case NOT_CLOSED -> notClosedNote(progress);
            case SPANS_DAYS -> earlierDaysNote(progress);
            case PARTIAL -> firstReadingNote(progress);
            case IN_PROGRESS -> inProgressNote(progress);
            case COMPLETE, FROM_START, BASELINE, NO_DATA -> null;
        };
    }

    private String notClosedNote(DayProgress progress) {
        return progress.includesEarlierDays()
            ? "brak wieczornego odczytu; zawiera też wcześniejsze dni, od " + since(progress)
            : "brak wieczornego odczytu, reszta trafi do dzisiejszego wyniku";
    }

    private String earlierDaysNote(DayProgress progress) {
        return "zawiera też wcześniejsze dni, od " + since(progress);
    }

    private String since(DayProgress progress) {
        return progress.baseAt() == null
            ? "poprzedniego odczytu"
            : PolishFormat.dateTime(progress.baseAt(), clock.getZone());
    }

    private static Report.Today today(List<ChallengeView> current) {
        List<Report.Card> behind = withStatus(current, PaceStatus.BEHIND).filter(ReportComposer::notLost)
            .map(ReportComposer::card).toList();
        List<Report.Row> onTrack = withStatus(current, PaceStatus.ON_TRACK).filter(ReportComposer::notLost)
            .map(ReportComposer::row).toList();
        List<Report.Row> lost = Stream.concat(withStatus(current, PaceStatus.BEHIND), withStatus(current, PaceStatus.ON_TRACK))
            .filter(ReportComposer::lost).map(ReportComposer::row).toList();
        return new Report.Today(behind, onTrack, lost,
            (int) current.stream().filter(ReportComposer::upcoming).count(),
            (int) withStatus(current, PaceStatus.NOT_APPLICABLE).count());
    }

    /** Running and not finished, ending today or tomorrow, or behind plan tomorrow without more progress. */
    private static boolean atRisk(ChallengeView view) {
        boolean open = startedWith(view, PaceStatus.BEHIND) || startedWith(view, PaceStatus.ON_TRACK);
        return open && !lost(view) && !withinReach(view)
            && (view.pace().daysLeft() <= 2 || behindTomorrow(view) || flagged(view));
    }

    /** A goal called unrealistic is not at risk: nothing is left to save, so it is no reason to hurry. */
    private static boolean notLost(ChallengeView view) {
        return !lost(view);
    }

    private static boolean lost(ChallengeView view) {
        return view.forecast() != null && view.forecast().status() == ForecastStatus.UNREALISTIC;
    }

    /** One typical session finishes it, so it is no reason to hurry, whatever else would put it on the list. */
    private static boolean withinReach(ChallengeView view) {
        return view.forecast() != null && view.forecast().status() == ForecastStatus.WITHIN_REACH;
    }

    private static boolean flagged(ChallengeView view) {
        return view.forecast() != null && view.forecast().atRisk();
    }

    private static boolean behindTomorrow(ChallengeView view) {
        BigDecimal expectedTomorrow = view.pace().expectedByToday().add(view.pace().plannedPerDay());
        return progress(view).compareTo(expectedTomorrow) < 0;
    }

    private static Report.Risk risk(ChallengeView view) {
        return new Report.Risk(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            demand(view),
            "Do celu: %s · %s".formatted(PolishFormat.amount(view.pace().remaining(), view.unit()), lastDay(view)),
            forecast(view));
    }

    /** The finish forecast in words; nothing when there is none or too few days to make one. */
    private static Report.Forecast forecast(ChallengeView view) {
        Forecast forecast = view.forecast();
        if (forecast == null) {
            return null;
        }
        return switch (forecast.status()) {
            case ON_TIME -> note("Prognoza: cel %s, %s".formatted(PolishFormat.day(forecast.finishDate()), margin(forecast)),
                forecast, false);
            case LATE -> note("Zagrożone: przy obecnym tempie cel dopiero %s, %s po terminie"
                .formatted(PolishFormat.day(forecast.finishDate()), PolishFormat.days(forecast.daysLate())), forecast, true);
            case UNREALISTIC -> note(unrealistic(view), forecast, false);
            case WITHIN_REACH -> note("W zasięgu: wystarczy jeden aktywny dzień", forecast, false);
            case NO_PROGRESS -> note("Zagrożone: brak postępu w ostatnich dniach", forecast, true);
            case TOO_FEW_DAYS -> null;
        };
    }

    /** Nothing made at all is told apart: the other wording speaks of days that did not reach the pace. */
    private static String unrealistic(ChallengeView view) {
        return view.progress() == null || view.progress().signum() == 0
            ? "Nierealne: brak postępu od początku wyzwania"
            : "Nierealne: potrzeba %s dziennie, a tyle nie padało przez wystarczająco wiele dni"
            .formatted(PolishFormat.amount(view.pace().requiredPerDay(), view.unit()));
    }

    private static Report.Forecast note(String text, Forecast forecast, boolean warn) {
        return new Report.Forecast(forecast.approximate() ? text + " (orientacyjnie)" : text, warn);
    }

    private static String margin(Forecast forecast) {
        return forecast.daysLate() == 0
            ? "w ostatnim dniu"
            : "%s przed końcem".formatted(PolishFormat.days(-forecast.daysLate()));
    }

    /** What is left once today is over, spread over the days after today. */
    private static String demand(ChallengeView view) {
        long daysAfterToday = view.pace().daysLeft() - 1;
        return daysAfterToday == 0
            ? "dziś " + PolishFormat.amount(view.pace().remaining(), view.unit())
            : "od jutra %s dziennie".formatted(PolishFormat.amount(
                view.pace().remaining().divide(BigDecimal.valueOf(daysAfterToday), 3, RoundingMode.HALF_UP),
                view.unit()));
    }

    private static String lastDay(ChallengeView view) {
        return switch (Math.toIntExact(view.pace().daysLeft())) {
            case 1 -> "kończy się dziś o północy!";
            case 2 -> "jutro ostatni dzień!";
            default -> deadline(view);
        };
    }

    private static BigDecimal progress(ChallengeView view) {
        return view.progress() == null ? BigDecimal.ZERO : view.progress();
    }

    private static Stream<ChallengeView> withStatus(List<ChallengeView> current, PaceStatus status) {
        return current.stream().filter(view -> startedWith(view, status));
    }

    private static boolean startedWith(ChallengeView view, PaceStatus status) {
        return !upcoming(view) && status(view) == status;
    }

    private static boolean upcoming(ChallengeView view) {
        return view.phase() == ChallengePhase.UPCOMING;
    }

    private static PaceStatus status(ChallengeView view) {
        return view.pace() == null ? PaceStatus.NOT_APPLICABLE : view.pace().status();
    }

    private static Report.Card card(ChallengeView view) {
        Pace pace = view.pace();
        String remaining = "Do celu: %s · %s".formatted(PolishFormat.amount(pace.remaining(), view.unit()), deadline(view));
        return new Report.Card(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            percentOf(pace.expectedByToday(), view.goal()),
            "%s z %s".formatted(PolishFormat.amount(progress(view), view.unit()), PolishFormat.amount(view.goal(), view.unit())),
            PolishFormat.amount(pace.requiredPerDay(), view.unit()),
            remaining, forecast(view));
    }

    private static String deadline(ChallengeView view) {
        return view.pace().daysLeft() == 1
            ? "ostatni dzień!"
            : "%s, do %s".formatted(PolishFormat.days(view.pace().daysLeft()), PolishFormat.day(view.endDate()));
    }

    private static Report.Row row(ChallengeView view) {
        return new Report.Row(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            PolishFormat.amount(view.pace().requiredPerDay(), view.unit()), forecast(view));
    }

    private static int percent(BigDecimal percent) {
        return percent == null ? 0 : percent.setScale(0, RoundingMode.DOWN).intValue();
    }

    private static int percentOf(BigDecimal value, BigDecimal goal) {
        return value == null || goal == null || goal.signum() == 0
            ? 0
            : value.multiply(HUNDRED).divide(goal, 0, RoundingMode.HALF_UP).min(HUNDRED).intValue();
    }

    /** One-time challenges never have readings, so they would only fill the "no data" list. */
    private static boolean measured(DayChanges.Entry entry) {
        return entry.challenge().kind() != ChallengeKind.ONE_TIME;
    }

    /** Neither earned by that day nor at its goal. */
    private static boolean stillOpen(DayChanges.Entry entry, LocalDate date) {
        return !earnedBy(entry.challenge(), date) && !reachedGoal(entry);
    }

    private static boolean earnedBy(ChallengeView view, LocalDate date) {
        return view.earnedAt() != null && !view.earnedAt().toLocalDate().isAfter(date);
    }

    private static boolean reachedGoal(DayChanges.Entry entry) {
        ChallengeView view = entry.challenge();
        BigDecimal reached = entry.progress().progress();
        return view.goal() != null && reached != null
            && reached.compareTo(view.goal()) >= 0;
    }

    /** A week of steps is never called missed: it has its own result, and one week does not decide the badge. */
    private static boolean missed(ChallengeView view) {
        return !view.earned() && !ranked(view);
    }

    private static Group group(DayChanges.Entry entry) {
        DayProgress progress = entry.progress();
        return switch (progress.quality()) {
            case NO_DATA -> Group.UNKNOWN;
            case BASELINE -> Group.BASELINE;
            case COMPLETE, FROM_START -> changedOr(progress, Group.UNCHANGED);
            case SPANS_DAYS, NOT_CLOSED, PARTIAL -> changedOr(progress, Group.INCOMPLETE);
            case IN_PROGRESS -> changedOr(progress, sinceFirstReading(progress) ? Group.INCOMPLETE : Group.UNCHANGED);
        };
    }

    private static Group changedOr(DayProgress progress, Group whenZero) {
        return progress.delta().signum() == 0 ? whenZero : Group.PROGRESSED;
    }

    private static List<DayChanges.Entry> entries(Map<Group, List<DayChanges.Entry>> groups, Group group) {
        return groups.getOrDefault(group, List.of());
    }

    private static List<String> names(List<DayChanges.Entry> entries) {
        return titles(entries.stream().map(DayChanges.Entry::challenge).toList());
    }

    private static List<String> titles(List<ChallengeView> views) {
        return views.stream().map(ChallengeTitles::title).toList();
    }

    private LocalDate dayOf(Instant instant) {
        return LocalDate.ofInstant(instant, clock.getZone());
    }

    private enum Group {
        PROGRESSED,
        UNCHANGED,
        INCOMPLETE,
        UNKNOWN,
        BASELINE
    }
}
