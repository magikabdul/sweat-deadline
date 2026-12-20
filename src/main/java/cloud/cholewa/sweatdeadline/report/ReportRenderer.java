package cloud.cholewa.sweatdeadline.report;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ReportRenderer {

    private final ReportProperties properties;

    ReportMessage render(Report report) {
        return new ReportMessage(subject(report), TextLayout.render(report, properties.appUrl()),
            HtmlLayout.render(report, properties.appUrl()));
    }

    private static String subject(Report report) {
        String prefix = report.stale() ? "⚠ nieaktualne dane – " : "";
        String day = PolishFormat.day(report.date());
        return switch (report) {
            case Report.Morning morning -> "Sweat Deadline · %s: %s%s".formatted(day, prefix, state(morning));
            case Report.Evening evening -> "Sweat Deadline · %s wieczorem: %s%s".formatted(day, prefix, state(evening));
        };
    }

    private static String state(Report.Morning report) {
        return report.today().behind().isEmpty()
            ? "wszystko zgodnie z planem"
            : "do nadrobienia: " + report.today().behind().size();
    }

    private static String state(Report.Evening report) {
        return report.atRisk().isEmpty() ? "nic nie jest zagrożone" : "zagrożone jutro: " + report.atRisk().size();
    }
}
