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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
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

    /** Whole percent from which a challenge near its end counts as close to done. */
    private static final int NEAR_PERCENT = 90;
    private static final long NEAR_DAYS = 3;

    private final Clock clock;
    private final ReportProperties properties;

    Report.Morning morning(LocalDate date, ReportSources sources) {
        SyncState sync = sources.sync();
        boolean stale = notReadToday(date, sync);
        List<ChallengeView> current = sources.current();
        return new Report.Morning(date, stale, warnings(ReportKind.MORNING, stale, "dziś", sync), watch(date, sync),
            titles(sources.day().ended().stream().filter(ReportComposer::missed).toList()), overnight(date, sources),
            today(withoutRanked(current)), morningRanking(date, current, sources.endedWeeks()),
            offers(sources.available()), sources.followed().stream().map(ReportComposer::streak).toList());
    }

    /** What was earned after the evening e-mail went out, which could not name it. */
    private List<String> overnight(LocalDate date, ReportSources sources) {
        Instant since = sources.eveningSentAt() == null ? Instant.MIN : sources.eveningSentAt();
        Stream<ChallengeView> today = sources.current().stream().filter(view -> earnedOn(view, date));
        Stream<String> challenges = Stream.concat(sources.day().earned().stream(), today)
            .filter(view -> earnedAfter(view, since))
            .map(ChallengeTitles::title);
        Stream<String> badges = sources.earnedBadges().stream().map(ReportComposer::title);
        return Stream.concat(challenges, badges).distinct().toList();
    }

    private boolean earnedAfter(ChallengeView view, Instant since) {
        return view.earnedAt() != null && view.earnedAt().atZone(clock.getZone()).toInstant().isAfter(since);
    }

    private static boolean earnedOn(ChallengeView view, LocalDate date) {
        return view.earnedAt() != null && view.earnedAt().toLocalDate().equals(date);
    }

    private static String title(BadgeView view) {
        return ChallengeTitles.title(view.badgeKey(), view.name());
    }

    private static Report.Streak streak(BadgeView view) {
        return new Report.Streak(BadgeIcons.icon(view.badgeKey(), view.categoryId()),
            ChallengeTitles.title(view.badgeKey(), view.name()), progress(view));
    }

    private static String progress(BadgeView view) {
        return "%s (%d%%)".formatted(PolishFormat.progress(view.progress(), view.target(), view.unit()), view.percent());
    }

    /**
     * One line instead of the list: how many there are, how many already run, and the nearest start. The full list is
     * in the application.
     */
    private static String offers(List<AvailableView> available) {
        if (available.isEmpty()) {
            return null;
        }
        long running = available.stream().filter(view -> view.phase() == ChallengePhase.RUNNING).count();
        String count = "%d do wyboru%s.".formatted(available.size(),
            running == 0 ? "" : ", w tym już trwających: " + running);
        return available.stream()
            .filter(view -> view.phase() == ChallengePhase.UPCOMING && view.startDate() != null)
            .min(Comparator.comparing(AvailableView::startDate))
            .map(view -> "%s Najbliższy start %s: „%s”.".formatted(count, PolishFormat.day(view.startDate()),
                ChallengeTitles.title(view.badgeKey(), view.name())))
            .orElse(count);
    }

    /** The badges earned that day and the progress made, as far as the watch has uploaded it. */
    Report.Evening evening(LocalDate date, ReportSources sources) {
        SyncState sync = sources.sync();
        boolean stale = notReadRecently(sync);
        DayChanges today = sources.day();
        Stream<String> challenges = today.earned().stream().map(ChallengeTitles::title);
        Stream<String> badges = sources.earnedBadges().stream()
            .filter(view -> date.equals(view.earnedDate()))
            .map(ReportComposer::title);
        return new Report.Evening(date, stale, warnings(ReportKind.EVENING, stale, "teraz", sync), watch(date, sync),
            Stream.concat(challenges, badges).distinct().toList(), changes(today), closing());
    }

    private String closing() {
        return EveningNotes.closing(PolishFormat.time(clock.instant(), clock.getZone()));
    }

    /** The weekly step challenge has no pace: it is in its own section, never among the plans or the risks. */
    private static List<ChallengeView> withoutRanked(List<ChallengeView> current) {
        return current.stream().filter(view -> !ranked(view)).toList();
    }

    private static boolean ranked(ChallengeView view) {
        return view.source() == ChallengeSource.AD_HOC;
    }

    /**
     * The ended weeks first, then the running one, but only while its podium is within reach: otherwise there is
     * nothing to do about it today.
     */
    private List<Report.Ranking> morningRanking(LocalDate date, List<ChallengeView> current,
                                                List<ChallengeView> endedWeeks) {
        List<ChallengeView> running = current.stream().filter(view -> podiumInReach(view, date)).toList();
        return ranking(running, reported(endedWeeks, date.minusDays(1)));
    }

    /**
     * On the podium, or the steps missing to it are no more than what the days left bring at the pace of the week so
     * far.
     */
    private static boolean podiumInReach(ChallengeView view, LocalDate date) {
        Standing standing = view.standing();
        if (!rankedAndStarted(view) || standing == null) {
            return false;
        }
        if (standing.onPodium() || standing.gap() == null) {
            return standing.onPodium();
        }
        long elapsed = Math.max(ChronoUnit.DAYS.between(view.startDate(), date), 1);
        long left = Math.max(ChronoUnit.DAYS.between(date, view.endDate()) + 1, 0);
        BigDecimal perDay = progress(view).divide(BigDecimal.valueOf(elapsed), 3, RoundingMode.HALF_UP);
        return standing.gap().compareTo(perDay.multiply(BigDecimal.valueOf(left))) <= 0;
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

    /** Finished challenges have no progress to report. */
    private Report.Changes changes(DayChanges day) {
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
            names(entries(groups, Group.BASELINE)));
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

    /**
     * Only what deserves attention today: the challenges behind plan that can still be saved, and those close to done
     * that are missing something. The rest is counted.
     */
    private static Report.Today today(List<ChallengeView> current) {
        List<ChallengeView> open = Stream.concat(withStatus(current, PaceStatus.BEHIND), withStatus(current, PaceStatus.ON_TRACK))
            .filter(ReportComposer::notLost).toList();
        List<ChallengeView> close = open.stream().filter(ReportComposer::isNear).toList();
        List<Report.Card> behind = withStatus(current, PaceStatus.BEHIND).filter(ReportComposer::notLost)
            .filter(view -> !isNear(view)).map(ReportComposer::card).toList();
        int onTrack = (int) withStatus(current, PaceStatus.ON_TRACK).filter(ReportComposer::notLost)
            .filter(view -> !isNear(view)).count();
        int lost = (int) Stream.concat(withStatus(current, PaceStatus.BEHIND), withStatus(current, PaceStatus.ON_TRACK))
            .filter(ReportComposer::lost).count();
        return new Report.Today(behind, close.stream().map(ReportComposer::nearLine).toList(), onTrack, lost);
    }

    /** One typical session finishes it, or at least nine tenths are made with three days or fewer to go. */
    private static boolean isNear(ChallengeView view) {
        return withinReach(view) || percent(view.percent()) >= NEAR_PERCENT && view.pace().daysLeft() <= NEAR_DAYS;
    }

    private static Report.Near nearLine(ChallengeView view) {
        return new Report.Near(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            "Brakuje %s · %s".formatted(PolishFormat.amount(view.pace().remaining(), view.unit()), deadline(view)),
            forecast(view));
    }

    /** A goal called unrealistic is nothing to save, so it is no reason to hurry. */
    private static boolean notLost(ChallengeView view) {
        return !lost(view);
    }

    private static boolean lost(ChallengeView view) {
        return view.forecast() != null && view.forecast().status() == ForecastStatus.UNREALISTIC;
    }

    /** One typical session finishes it, so it is no reason to hurry. */
    private static boolean withinReach(ChallengeView view) {
        return view.forecast() != null && view.forecast().status() == ForecastStatus.WITHIN_REACH;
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
