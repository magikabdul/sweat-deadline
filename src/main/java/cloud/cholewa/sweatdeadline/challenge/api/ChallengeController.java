package cloud.cholewa.sweatdeadline.challenge.api;

import cloud.cholewa.sweatdeadline.challenge.ChallengeHistory;
import cloud.cholewa.sweatdeadline.challenge.ChallengeQueryService;
import cloud.cholewa.sweatdeadline.challenge.ChallengeView;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/**
 * Joined challenges with progress and required pace (docs/api/rest.md).
 */
@RestController
@RequestMapping("/api/challenges")
@RequiredArgsConstructor
public class ChallengeController {

    private final ChallengeQueryService queries;

    /**
     * Without {@code month}: upcoming and running challenges, most at risk first. With {@code month}
     * ({@code 2026-12}): every challenge of that month, ended and left ones included.
     */
    @GetMapping
    public Mono<ResponseEntity<List<ChallengeView>>> list(@RequestParam(required = false) YearMonth month) {
        return (month == null ? queries.current() : queries.month(month)).map(ResponseEntity::ok);
    }

    @GetMapping("/{id}")
    public Mono<ResponseEntity<ChallengeView>> one(@PathVariable long id) {
        return queries.one(id).switchIfEmpty(Mono.error(() -> notFound(id))).map(ResponseEntity::ok);
    }

    @GetMapping("/{id}/history")
    public Mono<ResponseEntity<ChallengeHistory>> history(@PathVariable long id) {
        return queries.history(id).switchIfEmpty(Mono.error(() -> notFound(id))).map(ResponseEntity::ok);
    }

    private static ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No challenge " + id);
    }
}
