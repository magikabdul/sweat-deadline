package cloud.cholewa.sweatdeadline.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@WebFluxTest(StatusController.class)
@TestPropertySource(properties = "sweat-deadline.version=1.2.3")
class StatusControllerTest {

    @Autowired
    private WebTestClient client;

    @Test
    void returnsApplicationNameAndVersion() {
        client.get().uri("/api/status")
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.application").isEqualTo("sweat-deadline")
            .jsonPath("$.version").isEqualTo("1.2.3");
    }
}
