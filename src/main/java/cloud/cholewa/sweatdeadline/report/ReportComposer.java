package cloud.cholewa.sweatdeadline.report;

import cloud.cholewa.sweatdeadline.challenge.ChallengeKind;
import cloud.cholewa.sweatdeadline.challenge.ChallengePhase;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import cloud.cholewa.sweatdeadline.challenge.DayProgress;
import cloud.cholewa.sweatdeadline.challenge.Pace;
import cloud.cholewa.sweatdeadline.challenge.PaceStatus;
import cloud.cholewa.sweatdeadline.challenge.SyncState;
import cloud.cholewa.sweatdeadline.challenge.SyncStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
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

    private final Clock clock;

    Report compose(LocalDate date, DayChanges yesterday, List<ChallengeView> current, SyncState sync) {
        boolean stale = stale(date, sync);
        return new Report(date, stale, warnings(stale, sync), yesterday(date, yesterday, current), today(current));
    }

    /** The report is about yesterday, so only a read of the report's own day makes it fresh. */
    private boolean stale(LocalDate date, SyncState sync) {
        return sync.lastSuccessfulRun() == null || dayOf(sync.lastSuccessfulRun().startedAt()).isBefore(date);
    }

    private List<String> warnings(boolean stale, SyncState sync) {
        List<String> warnings = new ArrayList<>();
        if (sync.loginNeeded()) {
            warnings.add("Garmin wymaga ponownego logowania (tools/garmin-login). Do tego czasu dane się nie odświeżą.");
        }
        if (stale) {
            warnings.add(staleWarning(sync));
        }
        if (!stale && sync.lastRun() != null && sync.lastRun().status() != SyncStatus.OK) {
            warnings.add("Ostatnia synchronizacja była niepełna – część wyzwań może mieć starsze dane.");
        }
        return warnings;
    }

    private String staleWarning(SyncState sync) {
        if (sync.lastSuccessfulRun() == null) {
            return "Nie ma jeszcze żadnych danych z Garmina.";
        }
        String readAt = PolishFormat.dateTime(sync.lastSuccessfulRun().startedAt(), clock.getZone());
        return "Nie udało się dziś pobrać danych z Garmina. Poniżej stan z " + readAt + ".";
    }

    private Report.Yesterday yesterday(LocalDate date, DayChanges day, List<ChallengeView> current) {
        Map<Group, List<DayChanges.Entry>> groups = day.challenges().stream()
            .filter(ReportComposer::measured)
            .collect(Collectors.groupingBy(ReportComposer::group, () -> new EnumMap<>(Group.class), Collectors.toList()));
        return new Report.Yesterday(
            day.date(),
            entries(groups, Group.PROGRESSED).stream().map(this::line).toList(),
            entries(groups, Group.UNCHANGED).size(),
            names(entries(groups, Group.INCOMPLETE)),
            names(entries(groups, Group.UNKNOWN)),
            names(entries(groups, Group.BASELINE)),
            joined(date, day, current),
            titles(day.earned()),
            titles(day.ended().stream().filter(ReportComposer::notEarned).toList()));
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
            case COMPLETE, FROM_START, IN_PROGRESS, BASELINE, NO_DATA -> amount;
        };
    }

    private String note(DayProgress progress) {
        return switch (progress.quality()) {
            case NOT_CLOSED -> notClosedNote(progress);
            case SPANS_DAYS -> "zawiera też wcześniejsze dni, od " + since(progress);
            case PARTIAL -> "liczone od pierwszego odczytu, " + since(progress);
            case IN_PROGRESS -> "dzień trwa";
            case COMPLETE, FROM_START, BASELINE, NO_DATA -> null;
        };
    }

    private String notClosedNote(DayProgress progress) {
        return progress.includesEarlierDays()
            ? "brak wieczornego odczytu; zawiera też wcześniejsze dni, od " + since(progress)
            : "brak wieczornego odczytu, reszta trafi do dzisiejszego wyniku";
    }

    private String since(DayProgress progress) {
        return progress.baseAt() == null
            ? "poprzedniego odczytu"
            : PolishFormat.dateTime(progress.baseAt(), clock.getZone());
    }

    private static Report.Today today(List<ChallengeView> current) {
        List<Report.Card> behind = withStatus(current, PaceStatus.BEHIND).map(ReportComposer::card).toList();
        List<Report.Row> onTrack = withStatus(current, PaceStatus.ON_TRACK).map(ReportComposer::row).toList();
        return new Report.Today(behind, onTrack,
            (int) withStatus(current, PaceStatus.DONE).count(),
            (int) current.stream().filter(ReportComposer::upcoming).count(),
            (int) withStatus(current, PaceStatus.NOT_APPLICABLE).count());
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
        BigDecimal progress = view.progress() == null ? BigDecimal.ZERO : view.progress();
        String remaining = "Do celu: %s · %s".formatted(PolishFormat.amount(pace.remaining(), view.unit()), deadline(view));
        return new Report.Card(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            percentOf(pace.expectedByToday(), view.goal()),
            "%s z %s".formatted(PolishFormat.amount(progress, view.unit()), PolishFormat.amount(view.goal(), view.unit())),
            PolishFormat.amount(pace.requiredPerDay(), view.unit()),
            remaining);
    }

    private static String deadline(ChallengeView view) {
        return view.pace().daysLeft() == 1
            ? "ostatni dzień!"
            : "%s, do %s".formatted(PolishFormat.days(view.pace().daysLeft()), PolishFormat.day(view.endDate()));
    }

    private static Report.Row row(ChallengeView view) {
        return new Report.Row(ChallengeTitles.icon(view), ChallengeTitles.title(view), percent(view.percent()),
            PolishFormat.amount(view.pace().requiredPerDay(), view.unit()));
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

    private static boolean notEarned(ChallengeView view) {
        return !view.earned();
    }

    private static Group group(DayChanges.Entry entry) {
        DayProgress progress = entry.progress();
        return switch (progress.quality()) {
            case NO_DATA -> Group.UNKNOWN;
            case BASELINE -> Group.BASELINE;
            case COMPLETE, FROM_START -> changedOr(progress, Group.UNCHANGED);
            case SPANS_DAYS, NOT_CLOSED, PARTIAL, IN_PROGRESS -> changedOr(progress, Group.INCOMPLETE);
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
