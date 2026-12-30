package cloud.cholewa.sweatdeadline.report;

import java.util.List;

/** The plain text body. */
final class TextLayout extends ReportLayout {

    private final StringBuilder out = new StringBuilder();

    static String render(Report report, String appUrl) {
        TextLayout text = new TextLayout();
        text.line("SWEAT DEADLINE – " + PolishFormat.weekdayDay(report.date()));
        if (report.watch() != null) {
            text.line(report.watch());
        }
        report.warnings().forEach(text::warning);
        text.body(report);
        if (appUrl != null && !appUrl.isBlank()) {
            text.line("").line(appUrl);
        }
        return text.out.toString();
    }

    @Override
    void overnight(List<String> earned) {
        if (!earned.isEmpty()) {
            section("ZDOBYTE OD WIECZORNEGO E-MAILA");
            earned.forEach(name -> line("- 🏅 " + name));
        }
    }

    @Override
    void missed(List<String> missed) {
        if (!missed.isEmpty()) {
            line("");
        }
        names("Wczoraj zakończone bez celu", missed);
    }

    @Override
    void earned(List<String> earned) {
        if (!earned.isEmpty()) {
            section("ZDOBYTE OD RANA");
            earned.forEach(name -> line("- 🏅 " + name));
        }
    }

    @Override
    void doneToday(Report.Changes day) {
        changes(day);
    }

    @Override
    void quiet() {
        line("").line(EveningNotes.QUIET);
    }

    @Override
    void closing(String closing) {
        line("").line(closing);
    }

    @Override
    void ranking(List<Report.Ranking> ranking) {
        if (!ranking.isEmpty()) {
            section("RANKING KROKÓW");
        }
        ranking.forEach(this::rankingEntry);
    }

    @Override
    void offers(String offers) {
        if (offers != null) {
            section("NOWE WYZWANIA");
            line(offers);
            line("Pełna lista jest w aplikacji (Nowe wyzwania); dołączasz w Garmin Connect.");
        }
    }

    @Override
    void streaks(List<Report.Streak> streaks) {
        if (!streaks.isEmpty()) {
            section("SERIE I ODZNAKI");
            line(StreakLine.of(streaks));
        }
    }

    private void rankingEntry(Report.Ranking entry) {
        line("- %s: %s".formatted(entry.name(), entry.place()));
        line("  " + entry.gap());
    }

    private void forecast(Report.Forecast forecast) {
        if (forecast != null) {
            line("  " + forecast.text());
        }
    }

    private void warning(String warning) {
        line("").line("UWAGA: " + warning);
    }

    @Override
    void today(Report.Today today) {
        section("DO URATOWANIA DZIŚ");
        if (today.behind().isEmpty()) {
            line("Nic do nadrobienia.");
        }
        today.behind().forEach(this::card);
        if (!today.near().isEmpty()) {
            section("PRAWIE GOTOWE");
        }
        today.near().forEach(this::near);
        String tally = tally(today);
        if (tally != null) {
            line("").line(tally);
        }
    }

    private void card(Report.Card card) {
        line("- %s: dziś %s".formatted(card.name(), card.requiredToday()));
        line("  %s (%d%%, plan %d%%). %s".formatted(card.progress(), card.percent(), card.expectedPercent(),
            card.remaining()));
        forecast(card.forecast());
    }

    private void near(Report.Near near) {
        line("- %s (%d%%): %s".formatted(near.name(), near.percent(), near.missing()));
        forecast(near.forecast());
    }

    private void changes(Report.Changes day) {
        if (!day.progressed().isEmpty()) {
            section("POSTĘP DZIŚ");
        }
        day.progressed().forEach(this::progress);
        if (day.unchanged() > 0) {
            line("Bez postępu: " + day.unchanged());
        }
        names("Brak postępu w niepełnym odczycie", day.incomplete());
        names("Brak danych (to nie znaczy zero)", day.unknown());
        names("Pierwszy odczyt, liczymy od teraz", day.baseline());
    }

    private void progress(Report.Line item) {
        String note = item.note() == null ? "" : " (" + item.note() + ")";
        line("- %s: %s%s".formatted(item.name(), item.amount(), note));
    }

    private void section(String title) {
        line("").line(title);
    }

    private void names(String label, List<String> names) {
        if (!names.isEmpty()) {
            line(label + ": " + String.join(", ", names));
        }
    }

    private TextLayout line(String text) {
        out.append(text).append('\n');
        return this;
    }
}
