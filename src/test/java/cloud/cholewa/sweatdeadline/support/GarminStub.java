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

/**
 * A stubbed Garmin Connect (API and token endpoint) on a local port; no call ever reaches the real Garmin.
 * Responses are set per path: queued ones are used once, in order, then the default one; unknown paths get 404.
 */
public final class GarminStub {

    public record Request(String method, String path, String query, String authorization, String body) {
    }

    public record Response(int status, String body, Duration delay) {
    }

    private final HttpServer server;
    private final Map<String, Deque<Response>> queued = new HashMap<>();
    private final Map<String, Response> defaults = new HashMap<>();
    private final List<Request> requests = new ArrayList<>();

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
        synchronized (this) {
            requests.add(new Request(exchange.getRequestMethod(), path, exchange.getRequestURI().getQuery(),
                exchange.getRequestHeaders().getFirst("Authorization"), body));
            Deque<Response> queue = queued.get(path);
            response = queue != null && !queue.isEmpty() ? queue.poll() : defaults.get(path);
        }
        if (response == null) {
            response = new Response(404, "{}", Duration.ZERO);
        }
        if (!response.delay().isZero()) {
            try {
                Thread.sleep(response.delay().toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(response.status(), bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
