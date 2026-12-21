package cloud.cholewa.sweatdeadline.challenge.api;

import cloud.cholewa.sweatdeadline.challenge.AvailableChallengeService;
import cloud.cholewa.sweatdeadline.challenge.AvailableChallenges;
import cloud.cholewa.sweatdeadline.challenge.AvailableView;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/**
 * Badge challenges the owner has not joined, and the "not interested" action (docs/api/rest.md). Read-only towards
 * Garmin: joining stays with the owner in Garmin Connect.
 */
@RestController
@RequestMapping("/api/available-challenges")
@RequiredArgsConstructor
public class AvailableChallengeController {

    private final AvailableChallengeService service;

    @GetMapping
    public Mono<ResponseEntity<AvailableChallenges>> list() {
        return service.list().map(ResponseEntity::ok);
    }

    @PostMapping("/{id}/hide")
    public Mono<ResponseEntity<AvailableView>> hide(@PathVariable long id) {
        return service.hide(id).switchIfEmpty(Mono.error(() -> notFound(id))).map(ResponseEntity::ok);
    }

    @PostMapping("/{id}/restore")
    public Mono<ResponseEntity<AvailableView>> restore(@PathVariable long id) {
        return service.restore(id).switchIfEmpty(Mono.error(() -> notFound(id))).map(ResponseEntity::ok);
    }

    private static ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No available challenge " + id);
    }
}
