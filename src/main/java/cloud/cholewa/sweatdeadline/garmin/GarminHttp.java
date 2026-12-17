package cloud.cholewa.sweatdeadline.garmin;

import java.util.concurrent.TimeoutException;
import org.springframework.core.codec.CodecException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;

/**
 * Shared HTTP rules of both Garmin clients. Messages name the call and the status only, never a body.
 */
final class GarminHttp {

    private GarminHttp() {
    }

    static WebClient webClient(WebClient.Builder builder, String baseUrl, GarminProperties properties) {
        return builder.clone()
            .baseUrl(baseUrl)
            .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
            .defaultHeader("X-Garmin-Client-Platform", "Android")
            .defaultHeader(HttpHeaders.ACCEPT, "application/json")
            .build();
    }

    static GarminException failureFor(HttpStatusCode status, String call) {
        int code = status.value();
        GarminFailure failure;
        if (code == 403) {
            failure = GarminFailure.FORBIDDEN;
        } else if (code == 429) {
            failure = GarminFailure.RATE_LIMITED;
        } else if (code == 404) {
            failure = GarminFailure.NOT_FOUND;
        } else if (status.is5xxServerError()) {
            failure = GarminFailure.UNAVAILABLE;
        } else {
            failure = GarminFailure.BAD_RESPONSE;
        }
        return new GarminException(failure, call + " answered HTTP " + code);
    }

    static Throwable translate(Throwable error, String call) {
        if (error instanceof GarminException) {
            return error;
        }
        if (error instanceof WebClientRequestException || error instanceof TimeoutException) {
            return new GarminException(GarminFailure.UNAVAILABLE, call + " is unreachable: " + error.getClass().getSimpleName());
        }
        if (error instanceof CodecException) {
            return new GarminException(GarminFailure.BAD_RESPONSE, call + " returned a response that cannot be read");
        }
        return error;
    }
}
