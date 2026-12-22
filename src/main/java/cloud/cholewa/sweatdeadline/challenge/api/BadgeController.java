package cloud.cholewa.sweatdeadline.challenge.api;

import cloud.cholewa.sweatdeadline.challenge.BadgeList;
import cloud.cholewa.sweatdeadline.challenge.BadgeService;
import cloud.cholewa.sweatdeadline.challenge.BadgeView;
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
 * Streaks and badges, and the owner's choices of which ones to follow (docs/api/rest.md). Read-only towards Garmin.
 */
@RestController
@RequestMapping("/api/badges")
@RequiredArgsConstructor
public class BadgeController {

    private final BadgeService service;

    @GetMapping
    public Mono<ResponseEntity<BadgeList>> list() {
        return service.list().map(ResponseEntity::ok);
    }

    @PostMapping("/{id}/track")
    public Mono<ResponseEntity<BadgeView>> track(@PathVariable long id) {
        return answer(service.track(id), id);
    }

    @PostMapping("/{id}/untrack")
    public Mono<ResponseEntity<BadgeView>> untrack(@PathVariable long id) {
        return answer(service.untrack(id), id);
    }

    @PostMapping("/{id}/hide")
    public Mono<ResponseEntity<BadgeView>> hide(@PathVariable long id) {
        return answer(service.hide(id), id);
    }

    @PostMapping("/{id}/restore")
    public Mono<ResponseEntity<BadgeView>> restore(@PathVariable long id) {
        return answer(service.restore(id), id);
    }

    private static Mono<ResponseEntity<BadgeView>> answer(Mono<BadgeView> change, long id) {
        return change.switchIfEmpty(Mono.error(() -> notFound(id))).map(ResponseEntity::ok);
    }

    private static ResponseStatusException notFound(long id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No badge " + id);
    }
}
