package cloud.cholewa.sweatdeadline.garmin;

import java.util.concurrent.TimeoutException;
import org.springframework.core.codec.CodecException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.codec.ClientCodecConfigurer;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

/**
 * Shared HTTP rules of both Garmin clients. Messages name the call and the status only, never a body.
 */
final class GarminHttp {

    /** The badge lists are unpaged arrays of a few hundred KB, above the 256 KiB default of WebClient. */
    private static final int MAX_IN_MEMORY_BYTES = 4 * 1024 * 1024;

    private GarminHttp() {
    }

    static WebClient webClient(WebClient.Builder builder, String baseUrl, GarminProperties properties) {
        return builder.clone()
            .baseUrl(baseUrl)
            .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
            .defaultHeader("X-Garmin-Client-Platform", "Android")
            .defaultHeader(HttpHeaders.ACCEPT, "application/json")
            .codecs(GarminHttp::allowLargeBodies)
            .build();
    }

    private static void allowLargeBodies(ClientCodecConfigurer codecs) {
        codecs.defaultCodecs().maxInMemorySize(MAX_IN_MEMORY_BYTES);
    }

    static GarminException failureFor(HttpStatusCode status, String call) {
        return new GarminException(failure(status), call + " answered HTTP " + status.value());
    }

    private static GarminFailure failure(HttpStatusCode status) {
        return switch (HttpStatus.resolve(status.value())) {
            case FORBIDDEN -> GarminFailure.FORBIDDEN;
            case NOT_FOUND -> GarminFailure.NOT_FOUND;
            case TOO_MANY_REQUESTS -> GarminFailure.RATE_LIMITED;
            case null, default -> status.is5xxServerError() ? GarminFailure.UNAVAILABLE : GarminFailure.BAD_RESPONSE;
        };
    }

    static Throwable translate(Throwable error, String call) {
        return switch (error) {
            case WebClientRequestException e -> unreachable(e, call);
            case TimeoutException e -> unreachable(e, call);
            case CodecException e -> new GarminException(GarminFailure.BAD_RESPONSE, call + " returned a response that cannot be read");
            default -> error;
        };
    }

    private static GarminException unreachable(Throwable error, String call) {
        return new GarminException(GarminFailure.UNAVAILABLE, call + " is unreachable: " + error.getClass().getSimpleName());
    }
}
