package cloud.cholewa.sweatdeadline.report;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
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
        String state = Stream.of(
                counted(report.today().behind().size(), "do uratowania: "),
                counted(report.today().near().size(), "prawie gotowe: "))
            .filter(Objects::nonNull)
            .collect(Collectors.joining(", "));
        return state.isEmpty() ? "wszystko zgodnie z planem" : state;
    }

    private static String counted(int count, String label) {
        return count == 0 ? null : label + count;
    }

    private static String state(Report.Evening report) {
        String state = Stream.of(badges(report), movement(report))
            .filter(Objects::nonNull)
            .collect(Collectors.joining(", "));
        return state.isEmpty() ? "bez odznak i bez postępu" : state;
    }

    private static String badges(Report.Evening report) {
        return report.earned().isEmpty()
            ? null
            : PolishFormat.counted(report.earned().size(), "odznaka", "odznaki", "odznak");
    }

    private static String movement(Report.Evening report) {
        return report.today().progressed().isEmpty()
            ? null
            : "ruch w " + PolishFormat.counted(report.today().progressed().size(), "wyzwaniu", "wyzwaniach",
            "wyzwaniach");
    }
}
