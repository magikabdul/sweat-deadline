package cloud.cholewa.sweatdeadline.challenge.api;

import cloud.cholewa.sweatdeadline.challenge.ChallengeQueryService;
import cloud.cholewa.sweatdeadline.challenge.DayChanges;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/**
 * What changed on one day (docs/api/rest.md).
 */
@RestController
@RequestMapping("/api/days")
@RequiredArgsConstructor
public class DayController {

    private final ChallengeQueryService queries;

    /**
     * @param date ISO date, {@code today} or {@code yesterday}, in Europe/Warsaw
     */
    @GetMapping("/{date}")
    public Mono<ResponseEntity<DayChanges>> day(@PathVariable String date) {
        return Mono.fromCallable(() -> parse(date)).flatMap(queries::day).map(ResponseEntity::ok);
    }

    private LocalDate parse(String date) {
        return switch (date) {
            case "today" -> queries.today();
            case "yesterday" -> queries.today().minusDays(1);
            default -> parseIso(date);
        };
    }

    private static LocalDate parseIso(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected an ISO date, 'today' or 'yesterday'");
        }
    }
}
