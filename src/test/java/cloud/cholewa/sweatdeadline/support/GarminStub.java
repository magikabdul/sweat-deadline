package cloud.cholewa.sweatdeadline.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

/**
 * A stubbed Garmin Connect (API and token endpoint) on a local port; no call ever reaches the real Garmin.
 * Responses are set per path: queued ones are used once, in order, then the default one; unknown paths get 404.
 */
public final class GarminStub {

    public record Request(String method, String path, String query, String authorization, String body) {
    }

    public record Response(int status, String body, Duration delay) {
    }

    private static final ScheduledExecutorService DELAYED =
        Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("garmin-stub-delay").factory());

    private final HttpServer server;
    private final Map<String, Deque<Response>> queued = new HashMap<>();
    private final Map<String, Response> defaults = new HashMap<>();
    private final List<Request> requests = new ArrayList<>();
    private final Map<String, Runnable> hooks = new HashMap<>();

    private GarminStub(HttpServer server) {
        this.server = server;
    }

    public static GarminStub start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            GarminStub stub = new GarminStub(server);
            server.createContext("/", stub::handle);
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
            return stub;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public synchronized void reset() {
        queued.clear();
        defaults.clear();
        requests.clear();
        hooks.clear();
    }

    /** Runs {@code action} each time {@code path} is requested, before it is answered (e.g. to move a test clock). */
    public synchronized void onRequest(String path, Runnable action) {
        hooks.put(path, action);
    }

    public synchronized void respond(String path, int status, String body) {
        defaults.put(path, new Response(status, body, Duration.ZERO));
    }

    public synchronized void enqueue(String path, int status, String body) {
        enqueue(path, status, body, Duration.ZERO);
    }

    public synchronized void enqueue(String path, int status, String body, Duration delay) {
        queued.computeIfAbsent(path, p -> new ArrayDeque<>()).add(new Response(status, body, delay));
    }

    public synchronized List<Request> requests() {
        return List.copyOf(requests);
    }

    public synchronized List<Request> requests(String path) {
        return requests.stream().filter(r -> r.path().equals(path)).toList();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Response response;
        Runnable hook;
        synchronized (this) {
            hook = hooks.get(path);
            requests.add(new Request(exchange.getRequestMethod(), path, exchange.getRequestURI().getQuery(),
                exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION), body));
            Deque<Response> queue = queued.get(path);
            response = queue != null && !queue.isEmpty() ? queue.poll() : defaults.get(path);
        }
        if (hook != null) {
            hook.run();
        }
        Response chosen = response != null ? response : new Response(HttpStatus.NOT_FOUND.value(), "{}", Duration.ZERO);
        if (chosen.delay().isZero()) {
            send(exchange, chosen);
            return;
        }
        // a slow Garmin: answered later from another thread, the handler thread is not blocked
        DELAYED.schedule(() -> sendQuietly(exchange, chosen), chosen.delay().toMillis(), TimeUnit.MILLISECONDS);
    }

    private static void sendQuietly(HttpExchange exchange, Response response) {
        try {
            send(exchange, response);
        } catch (IOException e) {
            exchange.close();
        }
    }

    private static void send(HttpExchange exchange, Response response) throws IOException {
        byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        exchange.sendResponseHeaders(response.status(), bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
