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
        String state = report.today().behind().isEmpty()
            ? "wszystko zgodnie z planem"
            : "do nadrobienia: " + report.today().behind().size();
        String prefix = report.stale() ? "⚠ nieaktualne dane – " : "";
        return "Sweat Deadline · %s: %s%s".formatted(PolishFormat.day(report.date()), prefix, state);
    }
}
