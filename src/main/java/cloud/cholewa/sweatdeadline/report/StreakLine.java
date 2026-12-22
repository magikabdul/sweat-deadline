package cloud.cholewa.sweatdeadline.report;

import java.util.List;
import java.util.stream.Collectors;

/** The one line of the morning e-mail about the followed streaks and badges. */
final class StreakLine {

    private StreakLine() {
    }

    static String of(List<Report.Streak> streaks) {
        return streaks.stream()
            .map(StreakLine::entry)
            .collect(Collectors.joining(" · "));
    }

    private static String entry(Report.Streak streak) {
        return "%s %s: %s".formatted(streak.icon(), streak.name(), streak.progress());
    }
}
