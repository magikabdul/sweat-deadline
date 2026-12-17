package cloud.cholewa.sweatdeadline.status;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * The smallest contract between the UI and the backend: the UI shows that the backend is up.
 */
@RestController
@RequestMapping("/api/status")
public class StatusController {

    private final StatusResponse status;

    public StatusController(
        @Value("${spring.application.name}") String application,
        @Value("${sweat-deadline.version:dev}") String version
    ) {
        this.status = new StatusResponse(application, version);
    }

    @GetMapping
    public Mono<ResponseEntity<StatusResponse>> status() {
        return Mono.just(ResponseEntity.ok(status));
    }
}
