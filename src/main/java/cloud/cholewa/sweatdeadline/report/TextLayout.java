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
    void yesterday(Report.Changes day) {
        changes("WCZORAJ, ", day);
    }

    @Override
    void doneToday(Report.Changes day) {
        changes("DZIŚ, ", day);
    }

    @Override
    void watchSync() {
        line("").line(EveningNotes.WATCH_SYNC);
    }

    @Override
    void risks(List<Report.Risk> risks) {
        section("ZAGROŻONE JUTRO");
        if (risks.isEmpty()) {
            line(EveningNotes.NOTHING_AT_RISK);
        }
        risks.forEach(this::risk);
    }

    @Override
    void ranking(List<Report.Ranking> ranking) {
        if (!ranking.isEmpty()) {
            section("RANKING KROKÓW");
        }
        ranking.forEach(this::rankingEntry);
    }

    @Override
    void offers(Report.Offers offers) {
        if (offers.isEmpty()) {
            return;
        }
        section("WYZWANIA, DO KTÓRYCH NIE DOŁĄCZYŁEŚ");
        offerGroup("Już trwają – każdy dzień zwłoki podnosi potrzebne tempo:", offers.running());
        offerGroup("Startują wkrótce:", offers.upcoming());
        line("").line("Dołączasz w Garmin Connect. Niechciane wyzwanie ukryjesz w aplikacji: Nowe wyzwania, Nie interesuje mnie.");
    }

    @Override
    void streaks(List<Report.Streak> streaks) {
        if (!streaks.isEmpty()) {
            section("SERIE I ODZNAKI");
            line(StreakLine.of(streaks));
        }
    }

    private void offerGroup(String title, List<Report.Offer> offers) {
        if (!offers.isEmpty()) {
            line(title);
        }
        offers.forEach(this::offerEntry);
    }

    private void offerEntry(Report.Offer offer) {
        line("- %s: %s".formatted(offer.name(), offer.detail()));
        line("  " + offer.note());
    }

    private void rankingEntry(Report.Ranking entry) {
        line("- %s: %s".formatted(entry.name(), entry.place()));
        line("  " + entry.gap());
    }

    private void risk(Report.Risk risk) {
        line("- %s: %s (%d%%)".formatted(risk.name(), risk.demand(), risk.percent()));
        line("  " + risk.detail());
        forecast(risk.forecast());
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
        section("PLAN NA DZIŚ");
        line(today.behind().isEmpty() ? "Nic do nadrobienia." : "Do nadrobienia:");
        today.behind().forEach(this::card);
        if (!today.onTrack().isEmpty()) {
            line("").line("Zgodnie z planem (dziś potrzeba):");
        }
        today.onTrack().forEach(this::row);
        if (!today.lost().isEmpty()) {
            line("").line("Nierealne, nie do nadrobienia (dziś potrzeba):");
        }
        today.lost().forEach(this::row);
        line("").line("Bez tempa: %d · jeszcze nie ruszyły: %d".formatted(today.withoutPace(), today.upcoming()));
    }

    private void card(Report.Card card) {
        line("- %s: dziś %s".formatted(card.name(), card.requiredToday()));
        line("  %s (%d%%, plan %d%%). %s".formatted(card.progress(), card.percent(), card.expectedPercent(),
            card.remaining()));
        forecast(card.forecast());
    }

    private void row(Report.Row row) {
        line("- %s: %s (%d%%)".formatted(row.name(), row.requiredToday(), row.percent()));
        forecast(row.forecast());
    }

    private void changes(String title, Report.Changes day) {
        section(title + PolishFormat.day(day.date()));
        if (day.progressed().isEmpty()) {
            line("Brak zanotowanych postępów.");
        }
        day.progressed().forEach(this::progress);
        if (day.unchanged() > 0) {
            line("Bez postępu: " + day.unchanged());
        }
        names("Brak postępu w niepełnym odczycie", day.incomplete());
        names("Brak danych (to nie znaczy zero)", day.unknown());
        names("Pierwszy odczyt, liczymy od teraz", day.baseline());
        names("Zaliczone", day.earned());
        names("Zakończone bez celu", day.missed());
        names("Nowe wyzwania", day.joined());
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
