package cloud.cholewa.sweatdeadline.report;

import java.util.List;
import org.springframework.web.util.HtmlUtils;

/**
 * The HTML body, in the look of the UI (frontend/src/styles.css). Mail clients ignore style sheets and most layout
 * CSS, so it is tables and inline styles.
 */
final class HtmlLayout extends ReportLayout {

    private static final String TEXT = "#1c2530";
    private static final String MUTED = "#62707f";
    private static final String LINE = "#dfe5ea";
    private static final String ACCENT = "#2563a8";
    private static final String WARN = "#b7791f";
    private static final String WARN_BG = "#fbf1dc";
    private static final String CARD = "background:#ffffff;border:1px solid " + LINE + ";border-radius:10px;";
    private static final String TABLE = "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"";

    private static final String BLOCK = "<div style=\"";
    private static final String MUTED_BLOCK = BLOCK + "color:";
    private static final String END = "</div>";
    private static final String DIV = "<div>";
    private static final String SPACED_CARD = BLOCK + CARD + "padding:12px;margin-bottom:8px;\">";

    private final StringBuilder out = new StringBuilder();

    static String render(Report report, String appUrl) {
        HtmlLayout html = new HtmlLayout();
        html.header(report);
        if (report.watch() != null) {
            html.muted(report.watch());
        }
        report.warnings().forEach(html::warning);
        html.body(report);
        html.footer(appUrl);
        return """
            <!DOCTYPE html>
            <html lang="pl"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1"></head>
            <body style="margin:0;padding:0;background:#f4f6f8;">
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#f4f6f8;"><tr><td align="center" style="padding:16px 8px;">
            <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:560px;font-family:system-ui,-apple-system,'Segoe UI',Arial,sans-serif;font-size:14px;line-height:1.45;color:%s;text-align:left;"><tr><td>
            %s</td></tr></table>
            </td></tr></table>
            </body></html>
            """.formatted(TEXT, html.out);
    }

    private void header(Report report) {
        add(BLOCK + "font-size:22px;\"><span style=\"font-weight:800;\">sweat</span> "
            + "<span style=\"font-weight:300;color:" + ACCENT + ";\">deadline</span>" + END);
        add(MUTED_BLOCK + MUTED + ";margin-bottom:12px;\">" + escape(PolishFormat.weekdayDay(report.date()))
            + END);
    }

    @Override
    void overnight(List<String> earned) {
        badges("Zdobyte od wieczornego e-maila", earned);
    }

    @Override
    void earned(List<String> earned) {
        badges("Zdobyte od rana", earned);
    }

    private void badges(String title, List<String> earned) {
        if (earned.isEmpty()) {
            return;
        }
        heading(title);
        add(BLOCK + CARD + "padding:4px 12px;\">" + TABLE + ">");
        earned.forEach(name -> add("<tr><td style=\"padding:6px 0;\">🏅 " + escape(name) + "</td></tr>"));
        add("</table>" + END);
    }

    @Override
    void missed(List<String> missed) {
        names("Wczoraj zakończone bez celu", missed);
    }

    @Override
    void doneToday(Report.Changes day) {
        changes(day);
    }

    @Override
    void quiet() {
        add(SPACED_CARD + EveningNotes.QUIET + END);
    }

    @Override
    void closing(String closing) {
        muted(closing);
    }

    @Override
    void ranking(List<Report.Ranking> ranking) {
        if (!ranking.isEmpty()) {
            heading("Ranking kroków");
        }
        ranking.forEach(this::rankingEntry);
    }

    @Override
    void offers(String offers) {
        if (offers == null) {
            return;
        }
        add(SPACED_CARD + BLOCK + "font-weight:600;\">🆕 Nowe wyzwania" + END + DIV + escape(offers) + END
            + MUTED_BLOCK + MUTED + ";margin-top:4px;\">Pełna lista jest w aplikacji (Nowe wyzwania); dołączasz w Garmin Connect."
            + END + END);
    }

    @Override
    void streaks(List<Report.Streak> streaks) {
        if (streaks.isEmpty()) {
            return;
        }
        add(SPACED_CARD + BLOCK + "font-weight:600;\">Serie i odznaki" + END
            + DIV + escape(StreakLine.of(streaks)) + END + END);
    }

    private void rankingEntry(Report.Ranking entry) {
        add(SPACED_CARD
            + BLOCK + "font-weight:600;\">" + entry.icon() + " " + escape(entry.name()) + END
            + DIV + escape(entry.place()) + END
            + MUTED_BLOCK + MUTED + ";\">" + escape(entry.gap()) + END + END);
    }

    private static String forecast(Report.Forecast forecast) {
        if (forecast == null) {
            return "";
        }
        String color = forecast.warn() ? WARN : MUTED;
        String weight = forecast.warn() ? "font-weight:600;" : "";
        return BLOCK + "margin-top:4px;color:" + color + ";" + weight + "\">" + escape(forecast.text()) + END;
    }

    private static String titleRow(String icon, String name, String demand) {
        return TABLE + "><tr>"
            + "<td style=\"font-weight:600;\">" + icon + " " + escape(name) + "</td>"
            + "<td align=\"right\" style=\"font-weight:700;color:" + WARN + ";white-space:nowrap;\">"
            + escape(demand) + "</td>"
            + "</tr></table>";
    }

    private void warning(String warning) {
        add(BLOCK + "background:" + WARN_BG + ";border:1px solid " + WARN
            + ";border-radius:10px;padding:10px 12px;margin-bottom:8px;\">⚠️ " + escape(warning) + END);
    }

    @Override
    void today(Report.Today today) {
        heading("Do uratowania dziś");
        if (today.behind().isEmpty()) {
            add(BLOCK + CARD + "padding:12px;\">Nic do nadrobienia 💪" + END);
        }
        today.behind().forEach(this::card);
        if (!today.near().isEmpty()) {
            heading("Prawie gotowe");
        }
        today.near().forEach(this::near);
        String tally = tally(today);
        if (tally != null) {
            muted(tally);
        }
    }

    private void near(Report.Near near) {
        add(SPACED_CARD
            + BLOCK + "font-weight:600;\">" + near.icon() + " " + escape(near.name()) + " <span style=\"color:" + MUTED
            + ";font-weight:400;\">" + near.percent() + "%</span>" + END
            + DIV + escape(near.missing()) + END
            + forecast(near.forecast()) + END);
    }

    private void card(Report.Card card) {
        add(SPACED_CARD
            + titleRow(card.icon(), card.name(), "dziś " + card.requiredToday())
            + bar(card.percent())
            + DIV + escape(card.progress()) + " · " + card.percent() + "% <span style=\"color:" + MUTED + ";\">(plan: "
            + card.expectedPercent() + "%)</span>" + END
            + MUTED_BLOCK + MUTED + ";\">" + escape(card.remaining()) + END
            + forecast(card.forecast()) + END);
    }

    private static String bar(int percent) {
        String filled = percent > 0
            ? "<td width=\"" + percent + "%\" style=\"background:" + WARN + ";height:8px;font-size:0;\">&nbsp;</td>"
            : "";
        String empty = percent < 100 ? "<td style=\"background:" + LINE + ";height:8px;font-size:0;\">&nbsp;</td>" : "";
        return TABLE + " style=\"margin:8px 0;\"><tr>" + filled + empty + "</tr></table>";
    }

    private void changes(Report.Changes day) {
        if (!day.progressed().isEmpty()) {
            heading("Postęp dziś");
            add(BLOCK + CARD + "padding:4px 12px;\">" + TABLE + ">");
            day.progressed().forEach(this::progress);
            add("</table>" + END);
        }
        if (day.unchanged() > 0) {
            muted("Bez postępu: " + day.unchanged());
        }
        names("Brak postępu w niepełnym odczycie", day.incomplete());
        names("Brak danych (to nie znaczy zero)", day.unknown());
        names("Pierwszy odczyt, liczymy od teraz", day.baseline());
    }

    private void progress(Report.Line line) {
        String note = line.note() == null
            ? ""
            : MUTED_BLOCK + MUTED + ";font-size:12px;\">" + escape(line.note()) + END;
        tableRow(line.icon() + " " + escape(line.name()) + note, "<b>" + escape(line.amount()) + "</b>");
    }

    private void tableRow(String left, String right) {
        add("<tr><td style=\"padding:6px 0;border-top:1px solid " + LINE + ";\">" + left + "</td>"
            + "<td align=\"right\" valign=\"top\" style=\"padding:6px 0 6px 8px;border-top:1px solid " + LINE
            + ";white-space:nowrap;\">" + right + "</td></tr>");
    }

    private void footer(String appUrl) {
        if (appUrl != null && !appUrl.isBlank()) {
            add(BLOCK + "margin-top:16px;\"><a href=\"" + escape(appUrl) + "\" style=\"color:" + ACCENT
                + ";\">Otwórz sweat-deadline</a>" + END);
        }
    }

    private void heading(String title) {
        add("<h2 style=\"font-size:16px;margin:18px 0 8px;\">" + escape(title) + "</h2>");
    }

    private void names(String label, List<String> names) {
        if (!names.isEmpty()) {
            muted(label + ": " + String.join(", ", names));
        }
    }

    private void muted(String text) {
        add(MUTED_BLOCK + MUTED + ";margin-top:6px;\">" + escape(text) + END);
    }

    private void add(String fragment) {
        out.append(fragment).append('\n');
    }

    /** Escapes markup only; Polish letters stay as they are in the UTF-8 body. */
    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }
}
